package com.stanislav.pb_test.funding.entity;

import java.time.Instant;
import java.util.List;


import com.stanislav.pb_test.funding.exception.FundingRequestFullyPaidException;
import com.stanislav.pb_test.funding.exception.FundingRequestSuspendedException;
import com.stanislav.pb_test.funding.exception.PaymentAlreadyExistsException;
import com.stanislav.pb_test.funding.exception.ScheduleItemNotFoundException;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * An approved series of transfers between one pair of wallets.
 * Wallets and schedule are immutable; only the status and the payment state of items change.
 * All state changes must happen on an instance loaded with a write lock.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FundingRequest {

    @Id
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long sourceWalletId;

    @Column(nullable = false, updatable = false)
    private Long targetWalletId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FundingRequestStatus status;

    @Column(nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "fundingRequest")
    @OrderBy("dueDate, id")
    private List<ScheduleItem> items;

    public boolean isSuspended() {
        return status == FundingRequestStatus.SUSPENDED;
    }

    public ScheduleItem item(long itemId) {
        return items.stream()
                .filter(item -> item.getId() == itemId)
                .findFirst()
                .orElseThrow(() -> new ScheduleItemNotFoundException(id, itemId));
    }

    /** Payments of a suspended request can be neither created nor confirmed. */
    public void requireNotSuspended() {
        if (isSuspended()) {
            throw new FundingRequestSuspendedException(id);
        }
    }

    /** At most one payment per schedule item, and none while the request is suspended. */
    public void requirePaymentAllowed(ScheduleItem item) {
        requireNotSuspended();
        if (item.hasPayment()) {
            throw new PaymentAlreadyExistsException(item.getId(), item.getPaymentId());
        }
    }

    public void assignPayment(ScheduleItem item, long paymentId, PaymentOrigin origin) {
        requirePaymentAllowed(item);
        item.assignPayment(paymentId, origin);
    }

    public void markItemPaid(ScheduleItem item, Instant now) {
        requireNotSuspended();
        item.markPaid(now);
        status = paymentStatus();
        updatedAt = now;
    }

    /** Idempotent: suspending a suspended request does nothing. */
    public void suspend(Instant now) {
        if (status == FundingRequestStatus.FULLY_PAID) {
            throw new FundingRequestFullyPaidException(id);
        }
        status = FundingRequestStatus.SUSPENDED;
        updatedAt = now;
    }

    /** Idempotent: resuming an active request does nothing. Restores the status from the paid items. */
    public void resume(Instant now) {
        if (isSuspended()) {
            status = paymentStatus();
            updatedAt = now;
        }
    }

    private FundingRequestStatus paymentStatus() {
        long paid = items.stream().filter(ScheduleItem::isPaid).count();
        if (paid == 0) {
            return FundingRequestStatus.APPROVED;
        }
        return paid == items.size() ? FundingRequestStatus.FULLY_PAID : FundingRequestStatus.PARTIALLY_PAID;
    }
}
