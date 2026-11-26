package com.stanislav.pb_test.payment.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.stanislav.pb_test.IntegrationTest;
import com.stanislav.pb_test.payment.dto.PaymentDraft;
import com.stanislav.pb_test.payment.entity.Payment;
import com.stanislav.pb_test.payment.entity.PaymentStatus;
import com.stanislav.pb_test.wallet.exception.InsufficientFundsException;

/** The "high concurrent load" part of the requirements: races must not lose or create money. */
class PaymentConcurrencyTest extends IntegrationTest {

    private static final int THREADS = 16;

    @Autowired
    PaymentService payments;

    @Test
    void concurrentConfirmationsOfOnePaymentMoveMoneyOnce() throws Exception {
        long wallet = wallet("0.00");
        long paymentId = payments.create(PaymentDraft.topUp(wallet, new BigDecimal("10.00")), "k").getId();

        List<Future<Payment>> results = runConcurrently(
                IntStream.range(0, THREADS).<Callable<Payment>>mapToObj(i -> () -> payments.confirm(paymentId)).toList());

        for (Future<Payment> result : results) {
            assertThat(result.get().getStatus()).isEqualTo(PaymentStatus.POSTED);
        }
        assertThat(balance(wallet)).isEqualByComparingTo("10.00");
        assertThat(ledgerBalance(wallet)).isEqualByComparingTo("10.00");
    }

    @Test
    void concurrentWithdrawalsNeverMakeBalanceNegative() throws Exception {
        long wallet = wallet("100.00");
        List<Long> paymentIds = IntStream.range(0, THREADS)
                .mapToObj(i -> payments.create(PaymentDraft.withdrawal(wallet, new BigDecimal("10.00")), "k" + i).getId())
                .toList();

        List<Future<Payment>> results = runConcurrently(
                paymentIds.stream().<Callable<Payment>>map(id -> () -> payments.confirm(id)).toList());

        long succeeded = 0;
        for (Future<Payment> result : results) {
            try {
                result.get();
                succeeded++;
            } catch (ExecutionException e) {
                assertThat(e.getCause()).isInstanceOf(InsufficientFundsException.class);
            }
        }
        assertThat(succeeded).isEqualTo(10);
        assertThat(balance(wallet)).isEqualByComparingTo("0.00");
        assertThat(ledgerBalance(wallet)).isEqualByComparingTo("0.00");
    }

    @Test
    void oppositeTransfersDoNotDeadlockAndKeepTotal() throws Exception {
        long a = wallet("1000.00");
        long b = wallet("1000.00");
        List<Long> paymentIds = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            var draft = i % 2 == 0
                    ? PaymentDraft.transfer(a, b, new BigDecimal("7.00"))
                    : PaymentDraft.transfer(b, a, new BigDecimal("3.00"));
            paymentIds.add(payments.create(draft, "k" + i).getId());
        }

        List<Future<Payment>> results = runConcurrently(
                paymentIds.stream().<Callable<Payment>>map(id -> () -> payments.confirm(id)).toList());

        for (Future<Payment> result : results) {
            result.get(); // a deadlock would surface here as an exception
        }
        // 8 transfers of 7 from a to b, 8 transfers of 3 from b to a
        assertThat(balance(a)).isEqualByComparingTo("968.00");
        assertThat(balance(b)).isEqualByComparingTo("1032.00");
        assertThat(ledgerBalance(a)).isEqualByComparingTo(balance(a));
        assertThat(ledgerBalance(b)).isEqualByComparingTo(balance(b));
    }

    @Test
    void concurrentCreatesWithSameIdempotencyKeyCreateOnePayment() throws Exception {
        long wallet = wallet("0.00");
        var draft = PaymentDraft.topUp(wallet, new BigDecimal("10.00"));

        List<Future<Payment>> results = runConcurrently(
                IntStream.range(0, THREADS).<Callable<Payment>>mapToObj(i -> () -> payments.create(draft, "same")).toList());

        long firstId = results.get(0).get().getId();
        for (Future<Payment> result : results) {
            assertThat(result.get().getId()).isEqualTo(firstId);
        }
        assertThat(paymentCount()).isEqualTo(1);
    }
}
