package com.stanislav.pb_test.payment.dto;

import java.math.BigDecimal;

import com.stanislav.pb_test.payment.validation.DifferentWallets;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

@DifferentWallets
public record TransferRequest(
        @NotNull Long sourceWalletId,
        @NotNull Long targetWalletId,
        @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2) BigDecimal amount) {
}
