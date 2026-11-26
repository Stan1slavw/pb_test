package com.stanislav.pb_test.wallet.entity;

import java.math.BigDecimal;
import java.time.Instant;

import com.stanislav.pb_test.wallet.exception.InsufficientFundsException;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Wallet {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String ownerName;

    @Column(nullable = false)
    private BigDecimal balance;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    public Wallet(String ownerName, Instant now) {
        this.ownerName = ownerName;
        this.balance = BigDecimal.ZERO;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** Must be called on a wallet loaded with a write lock. */
    public void credit(BigDecimal amount, Instant now) {
        balance = balance.add(amount);
        updatedAt = now;
    }

    /** Must be called on a wallet loaded with a write lock. */
    public void debit(BigDecimal amount, Instant now) {
        if (balance.compareTo(amount) < 0) {
            throw new InsufficientFundsException(id);
        }
        balance = balance.subtract(amount);
        updatedAt = now;
    }
}
