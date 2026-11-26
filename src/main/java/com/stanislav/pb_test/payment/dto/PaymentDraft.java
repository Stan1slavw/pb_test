package com.stanislav.pb_test.payment.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

import com.stanislav.pb_test.payment.entity.Payment;
import com.stanislav.pb_test.payment.entity.PaymentType;

/** Everything needed to create a payment. Guarantees a consistent combination of type and wallets. */
public record PaymentDraft(PaymentType type, Long sourceWalletId, Long targetWalletId, BigDecimal amount) {

    public PaymentDraft {
        Objects.requireNonNull(type, "type");
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Amount must be positive");
        }
        boolean walletsMatchType = switch (type) {
            case TOP_UP -> sourceWalletId == null && targetWalletId != null;
            case WITHDRAWAL -> sourceWalletId != null && targetWalletId == null;
            case TRANSFER -> sourceWalletId != null && targetWalletId != null;
        };
        if (!walletsMatchType) {
            throw new IllegalArgumentException("Wallets do not match payment type " + type);
        }
    }

    public Payment toPayment(String idempotencyKey, Instant now) {
        return new Payment(type, sourceWalletId, targetWalletId, amount, idempotencyKey, now);
    }

    /** Whether a repeated create request with the same idempotency key asks for this very payment. */
    public boolean matches(Payment payment) {
        return type == payment.getType()
                && Objects.equals(sourceWalletId, payment.getSourceWalletId())
                && Objects.equals(targetWalletId, payment.getTargetWalletId())
                && amount.compareTo(payment.getAmount()) == 0;
    }

    public static PaymentDraft topUp(long walletId, BigDecimal amount) {
        return new PaymentDraft(PaymentType.TOP_UP, null, walletId, amount);
    }

    public static PaymentDraft withdrawal(long walletId, BigDecimal amount) {
        return new PaymentDraft(PaymentType.WITHDRAWAL, walletId, null, amount);
    }

    public static PaymentDraft transfer(long sourceWalletId, long targetWalletId, BigDecimal amount) {
        return new PaymentDraft(PaymentType.TRANSFER, sourceWalletId, targetWalletId, amount);
    }
}
