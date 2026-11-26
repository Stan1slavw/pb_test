package com.stanislav.pb_test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Base for tests against a real PostgreSQL: locking, constraints and concurrency
 * cannot be verified on an in-memory substitute. One container is shared by all test classes.
 */
@SpringBootTest
@ActiveProfiles("test")
public abstract class IntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    static {
        POSTGRES.start();
    }

    @Autowired
    protected JdbcTemplate jdbc;

    @BeforeEach
    void cleanDatabase() {
        // TRUNCATE does not fire the row-level append-only trigger of ledger_entry
        jdbc.execute("""
                TRUNCATE ledger_entry, funding_schedule_item, funding_request, payment, wallet
                RESTART IDENTITY CASCADE""");
    }

    /** Inserts a wallet with an opening ledger entry for its balance, as the ledger migration would. */
    protected long wallet(String balance) {
        long id = jdbc.queryForObject("INSERT INTO wallet (owner_name, balance) VALUES ('test', ?) RETURNING id",
                Long.class, new BigDecimal(balance));
        jdbc.update("""
                INSERT INTO ledger_entry (wallet_id, kind, entry_type, amount, balance_after)
                SELECT id, 'OPENING', 'CREDIT', balance, balance FROM wallet WHERE id = ? AND balance > 0""", id);
        return id;
    }

    protected BigDecimal balance(long walletId) {
        return jdbc.queryForObject("SELECT balance FROM wallet WHERE id = ?", BigDecimal.class, walletId);
    }

    /** Reconciliation: the cached balance equals the sum of the wallet's ledger entries. */
    protected BigDecimal ledgerBalance(long walletId) {
        return jdbc.queryForObject("""
                SELECT coalesce(sum(CASE entry_type WHEN 'CREDIT' THEN amount ELSE -amount END), 0)
                FROM ledger_entry WHERE wallet_id = ?""", BigDecimal.class, walletId);
    }

    /** Inserts an approved funding request; returns its id. */
    protected long fundingRequest(long sourceWalletId, long targetWalletId) {
        return jdbc.queryForObject("""
                INSERT INTO funding_request (source_wallet_id, target_wallet_id, status)
                VALUES (?, ?, 'APPROVED') RETURNING id""", Long.class, sourceWalletId, targetWalletId);
    }

    /** Inserts a schedule item; returns its id. */
    protected long scheduleItem(long requestId, LocalDate dueDate, String amount) {
        return jdbc.queryForObject("""
                INSERT INTO funding_schedule_item (funding_request_id, due_date, amount)
                VALUES (?, ?, ?) RETURNING id""", Long.class, requestId, dueDate, new BigDecimal(amount));
    }

    protected long paymentCount() {
        return jdbc.queryForObject("SELECT count(*) FROM payment", Long.class);
    }

    /**
     * Runs all tasks at the same moment on separate threads and returns their futures
     * (completed, possibly exceptionally).
     */
    protected static <T> List<Future<T>> runConcurrently(List<Callable<T>> tasks) throws InterruptedException {
        CountDownLatch start = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>();
        ExecutorService executor = Executors.newFixedThreadPool(tasks.size());
        for (Callable<T> task : tasks) {
            futures.add(executor.submit(() -> {
                start.await();
                return task.call();
            }));
        }
        start.countDown();
        executor.shutdown();
        if (!executor.awaitTermination(60, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Concurrent tasks did not finish in time");
        }
        return futures;
    }
}
