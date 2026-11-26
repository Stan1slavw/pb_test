package com.stanislav.pb_test.wallet.service;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.stanislav.pb_test.wallet.entity.LedgerEntry;
import com.stanislav.pb_test.wallet.entity.Wallet;

/** Wallets, their balances and ledgers. Balances change only through {@link #moveFunds}. */
public interface WalletService {

    Wallet create(String ownerName);

    /** @throws com.stanislav.pb_test.wallet.exception.WalletNotFoundException if the wallet does not exist */
    Wallet get(long id);

    Page<Wallet> list(Pageable pageable);

    /**
     * Wallet statement, newest entry first.
     *
     * @param beforeId only entries with a smaller id (the last id of the previous page); {@code null} for the newest
     */
    List<LedgerEntry> entries(long walletId, Long beforeId, int limit);

    /** @throws com.stanislav.pb_test.wallet.exception.WalletNotFoundException if the wallet does not exist */
    void requireExists(long id);

    /**
     * Debits {@code sourceId} (if not null) and credits {@code targetId} (if not null) on behalf of the payment,
     * and records a ledger entry for each wallet. Runs within the caller's (payment confirmation) transaction.
     *
     * @throws com.stanislav.pb_test.wallet.exception.InsufficientFundsException aborts the whole transaction
     */
    void moveFunds(long paymentId, Long sourceId, Long targetId, BigDecimal amount);
}
