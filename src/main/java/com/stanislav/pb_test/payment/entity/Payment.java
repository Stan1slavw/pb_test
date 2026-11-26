package com.stanislav.pb_test.payment.entity;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private PaymentType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus status;

    @Column(updatable = false)
    private Long sourceWalletId;

    @Column(updatable = false)
    private Long targetWalletId;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(updatable = false)
    private String idempotencyKey;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    private Instant postedAt;

    /** A new, not yet posted payment. Use {@code PaymentDraft#toPayment}, which validates the combination. */
    public Payment(PaymentType type, Long sourceWalletId, Long targetWalletId, BigDecimal amount,
                   String idempotencyKey, Instant now) {
        this.type = type;
        this.status = PaymentStatus.CREATED;
        this.sourceWalletId = sourceWalletId;
        this.targetWalletId = targetWalletId;
        this.amount = amount;
        this.idempotencyKey = idempotencyKey;
        this.createdAt = now;
    }

    public boolean isPosted() {
        return status == PaymentStatus.POSTED;
    }

    public void markPosted(Instant now) {
        if (isPosted()) {
            throw new IllegalStateException("Payment " + id + " is already posted");
        }
        status = PaymentStatus.POSTED;
        postedAt = now;
    }
}
