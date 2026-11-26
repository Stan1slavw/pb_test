package com.stanislav.pb_test.payment.exception;

import org.springframework.http.HttpStatus;

import com.stanislav.pb_test.common.exception.ApiException;

/** A transfer from a wallet to itself. */
public class SameWalletTransferException extends ApiException {

    public SameWalletTransferException() {
        super(HttpStatus.UNPROCESSABLE_CONTENT, "SAME_WALLET_TRANSFER", "Source and target wallets must differ");
    }
}
