package com.stanislav.pb_test.funding.service.impl;

import java.time.Clock;

import org.springframework.stereotype.Component;

import com.stanislav.pb_test.funding.entity.FundingRequest;
import com.stanislav.pb_test.funding.entity.ScheduleItem;
import com.stanislav.pb_test.funding.repository.FundingRequestRepository;
import com.stanislav.pb_test.payment.entity.Payment;
import com.stanislav.pb_test.payment.service.PaymentConfirmationListener;

import lombok.RequiredArgsConstructor;

/**
 * Plugs funding rules into payment confirmation: a payment of a suspended request is rejected,
 * a posted payment marks its schedule item as paid and updates the request status.
 * Payments that do not belong to a funding request are ignored.
 */
@Component
@RequiredArgsConstructor
public class FundingPaymentListener implements PaymentConfirmationListener {

    private final FundingRequestRepository repository;
    private final Clock clock;

    @Override
    public void beforeConfirm(Payment payment) {
        repository.findRequestIdByPaymentId(payment.getId())
                .flatMap(repository::lockById)
                .ifPresent(FundingRequest::requireNotSuspended);
    }

    @Override
    public void afterPosted(Payment payment) {
        repository.findRequestIdByPaymentId(payment.getId())
                .flatMap(repository::lockById)
                .ifPresent(request -> request.markItemPaid(itemOf(request, payment), clock.instant()));
    }

    private static ScheduleItem itemOf(FundingRequest request, Payment payment) {
        return request.getItems().stream()
                .filter(item -> payment.getId().equals(item.getPaymentId()))
                .findFirst()
                .orElseThrow();
    }
}
