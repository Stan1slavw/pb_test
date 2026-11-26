package com.stanislav.pb_test.payment.service;

import java.time.Instant;

import com.stanislav.pb_test.payment.dto.PaymentDraft;
import com.stanislav.pb_test.payment.entity.Payment;

/** Payment lifecycle: a payment is created first and moves money only when confirmed. */
public interface PaymentService {

    /**
     * Creates a payment for an external request. A retry with the same idempotency key returns
     * the payment created by the first attempt instead of creating a duplicate.
     *
     * @throws com.stanislav.pb_test.payment.exception.IdempotencyKeyReusedException if the key was used for another payment
     */
    Payment create(PaymentDraft draft, String idempotencyKey);

    /** Creates a payment within the caller's transaction (internal features, no idempotency key). */
    Payment create(PaymentDraft draft);

    Payment get(long id);

    /**
     * Confirms the payment and moves the money. Confirming an already posted payment is a no-op,
     * so a client may safely retry after a timeout. A lost lock race (lock timeout, deadlock) is retried
     * internally a few times; must be called outside of a transaction.
     *
     * @throws com.stanislav.pb_test.wallet.exception.InsufficientFundsException if the source wallet lacks money
     * @throws org.springframework.dao.PessimisticLockingFailureException if the retries did not help (HTTP 503)
     * @throws com.stanislav.pb_test.common.exception.ApiException when a {@link PaymentConfirmationListener}
     *         rejects the confirmation
     */
    Payment confirm(long id);

    /**
     * Forgets idempotency keys of payments created before {@code createdBefore}: after that a retry with
     * the same key creates a new payment. Keeps the unique index small over the years.
     *
     * @return number of expired keys
     */
    int expireIdempotencyKeys(Instant createdBefore, int batchSize);
}
