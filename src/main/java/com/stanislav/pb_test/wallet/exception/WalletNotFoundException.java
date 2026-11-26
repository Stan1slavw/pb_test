package com.stanislav.pb_test.wallet.exception;

import org.springframework.http.HttpStatus;

import com.stanislav.pb_test.common.exception.ApiException;

/** The wallet does not exist. */
public class WalletNotFoundException extends ApiException {

    public WalletNotFoundException(long walletId) {
        super(HttpStatus.NOT_FOUND, "WALLET_NOT_FOUND", "Wallet " + walletId + " not found");
    }
}
