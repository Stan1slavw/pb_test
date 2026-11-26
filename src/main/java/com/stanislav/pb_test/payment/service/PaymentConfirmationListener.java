package com.stanislav.pb_test.payment.service;

import com.stanislav.pb_test.payment.entity.Payment;

/**
 * Extension point for features built on top of payments (e.g. funding requests).
 * Both methods run inside the confirmation transaction: throwing an exception rejects
 * the confirmation and rolls back the money movement.
 * <p>
 * This keeps the payment core unaware of the features that use it.
 */
public interface PaymentConfirmationListener {

    /** Called before money moves. Throw to reject the confirmation. */
    default void beforeConfirm(Payment payment) {
    }

    /** Called after money has moved and the payment is marked as posted. */
    default void afterPosted(Payment payment) {
    }
}
