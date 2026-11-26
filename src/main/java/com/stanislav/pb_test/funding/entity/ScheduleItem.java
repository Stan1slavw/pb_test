package com.stanislav.pb_test.funding.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** One planned transfer of a funding request. Date and amount never change after approval. */
@Entity
@Table(name = "funding_schedule_item")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ScheduleItem {

    @Id
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "funding_request_id", updatable = false)
    private FundingRequest fundingRequest;

    @Column(nullable = false, updatable = false)
    private LocalDate dueDate;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    private Long paymentId;

    @Enumerated(EnumType.STRING)
    private PaymentOrigin paymentOrigin;

    private Instant paidAt;

    public boolean hasPayment() {
        return paymentId != null;
    }

    public boolean isPaid() {
        return paidAt != null;
    }

    void assignPayment(long paymentId, PaymentOrigin origin) {
        if (hasPayment()) {
            throw new IllegalStateException("Schedule item " + id + " already has payment " + this.paymentId);
        }
        this.paymentId = paymentId;
        this.paymentOrigin = origin;
    }

    void markPaid(Instant now) {
        if (!hasPayment()) {
            throw new IllegalStateException("Schedule item " + id + " has no payment");
        }
        this.paidAt = now;
    }
}
