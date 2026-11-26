package com.stanislav.pb_test.payment.exception;

import org.springframework.http.HttpStatus;

import com.stanislav.pb_test.common.exception.ApiException;

/** The payment does not exist. */
public class PaymentNotFoundException extends ApiException {

    public PaymentNotFoundException(long paymentId) {
        super(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "Payment " + paymentId + " not found");
    }
}
