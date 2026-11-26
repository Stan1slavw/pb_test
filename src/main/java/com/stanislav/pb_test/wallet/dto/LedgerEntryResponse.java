package com.stanislav.pb_test.wallet.dto;

import java.math.BigDecimal;
import java.time.Instant;

import com.stanislav.pb_test.wallet.entity.EntryKind;
import com.stanislav.pb_test.wallet.entity.EntryType;
import com.stanislav.pb_test.wallet.entity.LedgerEntry;

public record LedgerEntryResponse(long id, Long paymentId, EntryKind kind, EntryType entryType,
                                  BigDecimal amount, BigDecimal balanceAfter, Instant createdAt) {

    public static LedgerEntryResponse from(LedgerEntry entry) {
        return new LedgerEntryResponse(entry.getId(), entry.getPaymentId(), entry.getKind(), entry.getEntryType(),
                entry.getAmount(), entry.getBalanceAfter(), entry.getCreatedAt());
    }
}
