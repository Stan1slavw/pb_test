package com.stanislav.pb_test.wallet.dto;

import java.math.BigDecimal;
import java.time.Instant;

import com.stanislav.pb_test.wallet.entity.Wallet;

public record WalletResponse(long id, String ownerName, BigDecimal balance, Instant createdAt, Instant updatedAt) {

    public static WalletResponse from(Wallet wallet) {
        return new WalletResponse(wallet.getId(), wallet.getOwnerName(), wallet.getBalance(),
                wallet.getCreatedAt(), wallet.getUpdatedAt());
    }
}
