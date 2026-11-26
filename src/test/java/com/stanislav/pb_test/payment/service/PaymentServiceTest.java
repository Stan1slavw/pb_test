package com.stanislav.pb_test.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.stanislav.pb_test.IntegrationTest;
import com.stanislav.pb_test.payment.dto.PaymentDraft;
import com.stanislav.pb_test.payment.entity.Payment;
import com.stanislav.pb_test.payment.entity.PaymentStatus;
import com.stanislav.pb_test.payment.exception.IdempotencyKeyReusedException;
import com.stanislav.pb_test.payment.exception.SameWalletTransferException;
import com.stanislav.pb_test.wallet.exception.InsufficientFundsException;
import com.stanislav.pb_test.wallet.exception.WalletNotFoundException;

class PaymentServiceTest extends IntegrationTest {

    @Autowired
    PaymentService payments;

    @Test
    void createdPaymentDoesNotMoveMoneyUntilConfirmed() {
        long wallet = wallet("100.00");

        Payment payment = payments.create(PaymentDraft.topUp(wallet, new BigDecimal("50.00")), "k1");

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CREATED);
        assertThat(balance(wallet)).isEqualByComparingTo("100.00");

        Payment confirmed = payments.confirm(payment.getId());

        assertThat(confirmed.getStatus()).isEqualTo(PaymentStatus.POSTED);
        assertThat(confirmed.getPostedAt()).isNotNull();
        assertThat(balance(wallet)).isEqualByComparingTo("150.00");
    }

    @Test
    void transferMovesMoneyBetweenWallets() {
        long source = wallet("100.00");
        long target = wallet("0.00");

        Payment payment = payments.create(PaymentDraft.transfer(source, target, new BigDecimal("30.00")), "k1");
        payments.confirm(payment.getId());

        assertThat(balance(source)).isEqualByComparingTo("70.00");
        assertThat(balance(target)).isEqualByComparingTo("30.00");
    }

    @Test
    void withdrawalOfWholeBalanceIsAllowed() {
        long wallet = wallet("40.00");

        payments.confirm(payments.create(PaymentDraft.withdrawal(wallet, new BigDecimal("40.00")), "k1").getId());

        assertThat(balance(wallet)).isEqualByComparingTo("0.00");
    }

    @Test
    void confirmationWithInsufficientFundsIsRejectedAndChangesNothing() {
        long source = wallet("10.00");
        long target = wallet("0.00");
        Payment payment = payments.create(PaymentDraft.transfer(source, target, new BigDecimal("10.01")), "k1");

        assertThatThrownBy(() -> payments.confirm(payment.getId()))
                .isInstanceOf(InsufficientFundsException.class)
                .hasMessageContaining("Insufficient funds");

        assertThat(payments.get(payment.getId()).getStatus()).isEqualTo(PaymentStatus.CREATED);
        assertThat(balance(source)).isEqualByComparingTo("10.00");
        assertThat(balance(target)).isEqualByComparingTo("0.00");
    }

    @Test
    void rejectedPaymentCanBeConfirmedLaterWhenFundsArrive() {
        long wallet = wallet("0.00");
        Payment withdrawal = payments.create(PaymentDraft.withdrawal(wallet, new BigDecimal("5.00")), "k1");
        assertThatThrownBy(() -> payments.confirm(withdrawal.getId())).isInstanceOf(InsufficientFundsException.class);

        payments.confirm(payments.create(PaymentDraft.topUp(wallet, new BigDecimal("5.00")), "k2").getId());
        payments.confirm(withdrawal.getId());

        assertThat(balance(wallet)).isEqualByComparingTo("0.00");
    }

    @Test
    void repeatedConfirmationMovesMoneyOnce() {
        long wallet = wallet("0.00");
        Payment payment = payments.create(PaymentDraft.topUp(wallet, new BigDecimal("10.00")), "k1");

        payments.confirm(payment.getId());
        Payment again = payments.confirm(payment.getId());

        assertThat(again.getStatus()).isEqualTo(PaymentStatus.POSTED);
        assertThat(balance(wallet)).isEqualByComparingTo("10.00");
    }

    @Test
    void retryWithSameIdempotencyKeyReturnsSamePayment() {
        long wallet = wallet("0.00");
        var draft = PaymentDraft.topUp(wallet, new BigDecimal("10.00"));

        Payment first = payments.create(draft, "same-key");
        Payment retry = payments.create(draft, "same-key");

        assertThat(retry.getId()).isEqualTo(first.getId());
        assertThat(paymentCount()).isEqualTo(1);
    }

    @Test
    void idempotencyKeyCannotBeReusedForAnotherPayment() {
        long wallet = wallet("0.00");
        payments.create(PaymentDraft.topUp(wallet, new BigDecimal("10.00")), "same-key");

        assertThatThrownBy(() -> payments.create(PaymentDraft.topUp(wallet, new BigDecimal("11.00")), "same-key"))
                .isInstanceOf(IdempotencyKeyReusedException.class);
    }

    @Test
    void transferToSameWalletIsRejected() {
        long wallet = wallet("10.00");

        assertThatThrownBy(() -> payments.create(PaymentDraft.transfer(wallet, wallet, BigDecimal.ONE), "k1"))
                .isInstanceOf(SameWalletTransferException.class);
    }

    @Test
    void paymentToUnknownWalletIsRejected() {
        assertThatThrownBy(() -> payments.create(PaymentDraft.topUp(999, BigDecimal.ONE), "k1"))
                .isInstanceOf(WalletNotFoundException.class);
        assertThat(paymentCount()).isZero();
    }
}
