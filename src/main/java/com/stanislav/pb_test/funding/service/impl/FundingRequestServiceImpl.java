package com.stanislav.pb_test.funding.service.impl;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.hibernate.Hibernate;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.stanislav.pb_test.funding.dto.DueItem;
import com.stanislav.pb_test.funding.entity.FundingRequest;
import com.stanislav.pb_test.funding.entity.PaymentOrigin;
import com.stanislav.pb_test.funding.entity.ScheduleItem;
import com.stanislav.pb_test.funding.exception.FundingRequestNotFoundException;
import com.stanislav.pb_test.funding.repository.FundingRequestRepository;
import com.stanislav.pb_test.funding.service.FundingRequestService;
import com.stanislav.pb_test.payment.dto.PaymentDraft;
import com.stanislav.pb_test.payment.entity.Payment;
import com.stanislav.pb_test.payment.service.PaymentService;

import lombok.RequiredArgsConstructor;

/**
 * Every change to a request or its items takes the request row lock first,
 * so manual mode, auto mode and suspension are serialized per request.
 */
@Service
@RequiredArgsConstructor
public class FundingRequestServiceImpl implements FundingRequestService {

    private final FundingRequestRepository repository;
    private final PaymentService paymentService;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public Page<FundingRequest> list(Pageable pageable) {
        return repository.findAll(pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public FundingRequest get(long id) {
        return repository.findWithItemsById(id).orElseThrow(() -> new FundingRequestNotFoundException(id));
    }

    @Override
    @Transactional
    public FundingRequest suspend(long id) {
        FundingRequest request = lock(id);
        request.suspend(clock.instant());
        return withItems(request);
    }

    @Override
    @Transactional
    public FundingRequest resume(long id) {
        FundingRequest request = lock(id);
        request.resume(clock.instant());
        return withItems(request);
    }

    @Override
    @Transactional
    public Payment createManualPayment(long requestId, long itemId) {
        FundingRequest request = lock(requestId);
        ScheduleItem item = request.item(itemId);
        if (item.getPaymentOrigin() == PaymentOrigin.MANUAL) {
            // a repeated manual request: return the client's own payment instead of a conflict
            return paymentService.get(item.getPaymentId());
        }
        return createPayment(request, item, PaymentOrigin.MANUAL);
    }

    @Override
    @Transactional
    public Optional<Payment> createScheduledPayment(long requestId, long itemId) {
        FundingRequest request = lock(requestId);
        ScheduleItem item = request.item(itemId);
        if (request.isSuspended() || item.hasPayment()) {
            return Optional.empty();
        }
        return Optional.of(createPayment(request, item, PaymentOrigin.AUTO));
    }

    @Override
    @Transactional(readOnly = true)
    public List<DueItem> findDueItems(LocalDate today, long afterItemId, int limit) {
        return repository.findDueItems(today, afterItemId, Limit.of(limit));
    }

    private Payment createPayment(FundingRequest request, ScheduleItem item, PaymentOrigin origin) {
        request.requirePaymentAllowed(item);
        Payment payment = paymentService.create(
                PaymentDraft.transfer(request.getSourceWalletId(), request.getTargetWalletId(), item.getAmount()));
        request.assignPayment(item, payment.getId(), origin);
        return payment;
    }

    /** The response shows the schedule, which must be loaded before the transaction ends. */
    private static FundingRequest withItems(FundingRequest request) {
        Hibernate.initialize(request.getItems());
        return request;
    }

    private FundingRequest lock(long id) {
        return repository.lockById(id).orElseThrow(() -> new FundingRequestNotFoundException(id));
    }
}
