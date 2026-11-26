package com.stanislav.pb_test.wallet.entity;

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

/** One balance change of one wallet. Immutable: the table is append-only (enforced by a trigger). */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long walletId;

    @Column(updatable = false)
    private Long paymentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private EntryKind kind;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private EntryType entryType;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(nullable = false, updatable = false)
    private BigDecimal balanceAfter;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    private LedgerEntry(Wallet wallet, long paymentId, EntryType entryType, BigDecimal amount, Instant now) {
        this.walletId = wallet.getId();
        this.paymentId = paymentId;
        this.kind = EntryKind.PAYMENT;
        this.entryType = entryType;
        this.amount = amount;
        this.balanceAfter = wallet.getBalance();
        this.createdAt = now;
    }

    /** Records a debit that has just been applied to the wallet. */
    public static LedgerEntry debit(Wallet wallet, long paymentId, BigDecimal amount, Instant now) {
        return new LedgerEntry(wallet, paymentId, EntryType.DEBIT, amount, now);
    }

    /** Records a credit that has just been applied to the wallet. */
    public static LedgerEntry credit(Wallet wallet, long paymentId, BigDecimal amount, Instant now) {
        return new LedgerEntry(wallet, paymentId, EntryType.CREDIT, amount, now);
    }
}
