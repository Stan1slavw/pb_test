package com.stanislav.pb_test.funding.entity;

/** Who created the payment for a schedule item. */
public enum PaymentOrigin {
    /** The scheduled job, on or after the item's due date. */
    AUTO,
    /** A client request, allowed before the due date as well. */
    MANUAL
}
