package com.stanislav.pb_test.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import com.stanislav.pb_test.IntegrationTest;
import com.stanislav.pb_test.payment.dto.PaymentDraft;
import com.stanislav.pb_test.payment.entity.PaymentStatus;

import io.micrometer.core.instrument.MeterRegistry;

/**
 * Lock contention (lock_timeout is 500ms in tests): a confirmation that loses a lock race is retried
 * in a new transaction, and if the lock stays busy the client gets 503 with Retry-After.
 */
@AutoConfigureMockMvc
class PaymentResilienceTest extends IntegrationTest {

    @Autowired
    PaymentService payments;
    @Autowired
    DataSource dataSource;
    @Autowired
    TransactionTemplate transaction;
    @Autowired
    MeterRegistry registry;
    @Autowired
    MockMvc mvc;

    @Test
    void confirmationSucceedsWhenLockIsReleasedDuringRetries() throws Exception {
        long wallet = wallet("100.00");
        long paymentId = payments.create(PaymentDraft.withdrawal(wallet, new BigDecimal("10.00")), "k").getId();
        double retriesBefore = retries();

        // longer than lock_timeout, shorter than lock_timeout * attempts
        CompletableFuture<Void> lock = holdWalletLock(wallet, Duration.ofMillis(800));

        assertThat(payments.confirm(paymentId).getStatus()).isEqualTo(PaymentStatus.POSTED);
        lock.get(5, TimeUnit.SECONDS);
        assertThat(balance(wallet)).isEqualByComparingTo("90.00");
        assertThat(retries()).isGreaterThan(retriesBefore);
    }

    @Test
    void confirmationGivesUpWhenLockStaysBusyAndChangesNothing() throws Exception {
        long wallet = wallet("100.00");
        long paymentId = payments.create(PaymentDraft.withdrawal(wallet, new BigDecimal("10.00")), "k").getId();

        CompletableFuture<Void> lock = holdWalletLock(wallet, Duration.ofSeconds(4));

        assertThatThrownBy(() -> payments.confirm(paymentId)).isInstanceOf(PessimisticLockingFailureException.class);
        lock.get(10, TimeUnit.SECONDS);
        assertThat(payments.get(paymentId).getStatus()).isEqualTo(PaymentStatus.CREATED);
        assertThat(balance(wallet)).isEqualByComparingTo("100.00");
    }

    @Test
    void busyLockIsReportedAsRetriable503() throws Exception {
        long wallet = wallet("100.00");
        long paymentId = payments.create(PaymentDraft.withdrawal(wallet, new BigDecimal("10.00")), "k").getId();

        CompletableFuture<Void> lock = holdWalletLock(wallet, Duration.ofSeconds(4));

        mvc.perform(post("/api/payments/" + paymentId + "/confirm"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "1"))
                .andExpect(jsonPath("$.code").value("RESOURCE_BUSY"));
        lock.get(10, TimeUnit.SECONDS);

        // the retry the client is told to make succeeds once the lock is gone
        mvc.perform(post("/api/payments/" + paymentId + "/confirm"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("POSTED"));
    }

    @Test
    void confirmationRefusesToJoinRunningTransaction() {
        long wallet = wallet("0.00");
        long paymentId = payments.create(PaymentDraft.topUp(wallet, BigDecimal.ONE), "k").getId();

        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> payments.confirm(paymentId)))
                .isInstanceOf(IllegalStateException.class);
    }

    /** Holds SELECT ... FOR UPDATE on the wallet from another connection; returns once the lock is taken. */
    private CompletableFuture<Void> holdWalletLock(long walletId, Duration duration) throws InterruptedException {
        CountDownLatch locked = new CountDownLatch(1);
        CompletableFuture<Void> holder = CompletableFuture.runAsync(() -> {
            try (Connection connection = dataSource.getConnection()) {
                connection.setAutoCommit(false);
                try (PreparedStatement lock = connection.prepareStatement("SELECT id FROM wallet WHERE id = ? FOR UPDATE")) {
                    lock.setLong(1, walletId);
                    lock.executeQuery();
                }
                locked.countDown();
                Thread.sleep(duration.toMillis());
                connection.commit();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();
        return holder;
    }

    private double retries() {
        return registry.counter("db.transient_failures.retried").count();
    }
}
