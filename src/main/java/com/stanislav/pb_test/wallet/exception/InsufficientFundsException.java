package com.stanislav.pb_test.wallet.exception;

import org.springframework.http.HttpStatus;

import com.stanislav.pb_test.common.exception.ApiException;

/** The debit would make the balance negative. */
public class InsufficientFundsException extends ApiException {

    public InsufficientFundsException(long walletId) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, "INSUFFICIENT_FUNDS", "Insufficient funds in wallet " + walletId);
    }
}
