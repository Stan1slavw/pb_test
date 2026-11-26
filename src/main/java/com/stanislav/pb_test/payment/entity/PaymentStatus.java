package com.stanislav.pb_test.payment.entity;

public enum PaymentStatus {
    /** Created, money has not moved yet. */
    CREATED,
    /** Confirmed, money has moved. Final state. */
    POSTED
}
