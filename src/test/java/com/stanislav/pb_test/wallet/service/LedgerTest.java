package com.stanislav.pb_test.wallet.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;

import com.stanislav.pb_test.IntegrationTest;
import com.stanislav.pb_test.payment.dto.PaymentDraft;
import com.stanislav.pb_test.payment.service.PaymentService;
import com.stanislav.pb_test.wallet.entity.EntryKind;
import com.stanislav.pb_test.wallet.entity.EntryType;
import com.stanislav.pb_test.wallet.entity.LedgerEntry;
import com.stanislav.pb_test.wallet.exception.InsufficientFundsException;

class LedgerTest extends IntegrationTest {

    @Autowired
    WalletService wallets;
    @Autowired
    PaymentService payments;

    @Test
    void postedTransferWritesDebitAndCreditEntries() {
        long source = wallet("100.00");
        long target = wallet("0.00");
        long paymentId = payments.create(PaymentDraft.transfer(source, target, new BigDecimal("30.00")), "k").getId();

        payments.confirm(paymentId);

        LedgerEntry debit = latestEntry(source);
        assertThat(debit.getPaymentId()).isEqualTo(paymentId);
        assertThat(debit.getKind()).isEqualTo(EntryKind.PAYMENT);
        assertThat(debit.getEntryType()).isEqualTo(EntryType.DEBIT);
        assertThat(debit.getAmount()).isEqualByComparingTo("30.00");
        assertThat(debit.getBalanceAfter()).isEqualByComparingTo("70.00");

        LedgerEntry credit = latestEntry(target);
        assertThat(credit.getEntryType()).isEqualTo(EntryType.CREDIT);
        assertThat(credit.getBalanceAfter()).isEqualByComparingTo("30.00");

        assertThat(ledgerBalance(source)).isEqualByComparingTo(balance(source));
        assertThat(ledgerBalance(target)).isEqualByComparingTo(balance(target));
    }

    @Test
    void statementListsNewestEntryFirst() {
        long wallet = wallet("10.00");
        payments.confirm(payments.create(PaymentDraft.topUp(wallet, new BigDecimal("5.00")), "k1").getId());
        payments.confirm(payments.create(PaymentDraft.withdrawal(wallet, new BigDecimal("15.00")), "k2").getId());

        List<LedgerEntry> statement = wallets.entries(wallet, null, 100);

        assertThat(statement).extracting(LedgerEntry::getBalanceAfter)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("0.00"), new BigDecimal("15.00"), new BigDecimal("10.00"));
        assertThat(statement.get(2).getKind()).isEqualTo(EntryKind.OPENING);
    }

    @Test
    void failedConfirmationWritesNoEntries() {
        long wallet = wallet("1.00");
        long paymentId = payments.create(PaymentDraft.withdrawal(wallet, new BigDecimal("2.00")), "k").getId();

        assertThatThrownBy(() -> payments.confirm(paymentId)).isInstanceOf(InsufficientFundsException.class);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM ledger_entry WHERE payment_id = ?", Long.class, paymentId))
                .isZero();
    }

    @Test
    void ledgerIsAppendOnly() {
        long wallet = wallet("10.00");

        assertThatThrownBy(() -> jdbc.update("UPDATE ledger_entry SET amount = 1 WHERE wallet_id = ?", wallet))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM ledger_entry WHERE wallet_id = ?", wallet))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");
    }

    @Test
    void paymentCannotBePostedTwiceToSameWallet() {
        long wallet = wallet("0.00");
        long paymentId = payments.create(PaymentDraft.topUp(wallet, new BigDecimal("5.00")), "k").getId();
        payments.confirm(paymentId);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO ledger_entry (wallet_id, payment_id, kind, entry_type, amount, balance_after)
                VALUES (?, ?, 'PAYMENT', 'CREDIT', 5, 10)""", wallet, paymentId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private LedgerEntry latestEntry(long walletId) {
        return wallets.entries(walletId, null, 1).get(0);
    }
}
