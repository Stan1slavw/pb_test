package com.stanislav.pb_test.funding.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.stanislav.pb_test.funding.dto.DueItem;
import com.stanislav.pb_test.funding.entity.FundingRequest;
import com.stanislav.pb_test.payment.entity.Payment;

/** Approved funding requests: suspension and payments for schedule items. */
public interface FundingRequestService {

    Page<FundingRequest> list(Pageable pageable);

    /** Returns the request together with its schedule. */
    FundingRequest get(long id);

    /** Idempotent. A fully paid request cannot be suspended. */
    FundingRequest suspend(long id);

    /** Idempotent. Restores the status from the paid items. */
    FundingRequest resume(long id);

    /**
     * Manual mode: allowed at any time, also before the item's due date. Idempotent: if the item already has
     * a manually created payment (e.g. the client repeats a request after a timeout), that payment is returned.
     *
     * @throws com.stanislav.pb_test.funding.exception.PaymentAlreadyExistsException if the auto mode already
     *         created a payment for the item
     * @throws com.stanislav.pb_test.funding.exception.FundingRequestSuspendedException if the request is suspended
     */
    Payment createManualPayment(long requestId, long itemId);

    /**
     * Auto mode: creates the payment unless the item got a payment or the request got suspended
     * after it had been selected. Such items are skipped silently, that is not an error.
     */
    Optional<Payment> createScheduledPayment(long requestId, long itemId);

    /** Items due by {@code today} that still have no payment, in id order after {@code afterItemId}. */
    List<DueItem> findDueItems(LocalDate today, long afterItemId, int limit);
}
