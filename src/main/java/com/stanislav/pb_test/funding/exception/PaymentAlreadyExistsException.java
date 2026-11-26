package com.stanislav.pb_test.funding.exception;

import org.springframework.http.HttpStatus;

import com.stanislav.pb_test.common.exception.ApiException;

/** At most one payment can be created per schedule item. */
public class PaymentAlreadyExistsException extends ApiException {

    public PaymentAlreadyExistsException(long itemId, long paymentId) {
        super(HttpStatus.CONFLICT, "SCHEDULE_ITEM_ALREADY_HAS_PAYMENT", "Schedule item " + itemId + " already has payment " + paymentId);
    }
}
