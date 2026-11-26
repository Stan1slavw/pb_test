package com.stanislav.pb_test.payment.dto;

import java.math.BigDecimal;
import java.time.Instant;

import com.stanislav.pb_test.payment.entity.Payment;
import com.stanislav.pb_test.payment.entity.PaymentStatus;
import com.stanislav.pb_test.payment.entity.PaymentType;

public record PaymentResponse(long id, PaymentType type, PaymentStatus status, Long sourceWalletId,
                              Long targetWalletId, BigDecimal amount, Instant createdAt, Instant postedAt) {

    public static PaymentResponse from(Payment payment) {
        return new PaymentResponse(payment.getId(), payment.getType(), payment.getStatus(),
                payment.getSourceWalletId(), payment.getTargetWalletId(), payment.getAmount(),
                payment.getCreatedAt(), payment.getPostedAt());
    }
}
