package com.stanislav.pb_test.payment.entity;

public enum PaymentType {
    /** Money comes from outside into the target wallet. */
    TOP_UP,
    /** Money leaves the source wallet to outside. */
    WITHDRAWAL,
    /** Money moves from the source wallet to the target wallet. */
    TRANSFER
}
