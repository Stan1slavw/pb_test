package com.stanislav.pb_test.payment.scheduler;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.stanislav.pb_test.IntegrationTest;
import com.stanislav.pb_test.payment.dto.PaymentDraft;
import com.stanislav.pb_test.payment.entity.Payment;
import com.stanislav.pb_test.payment.service.PaymentService;

class IdempotencyKeyCleanupJobTest extends IntegrationTest {

    @Autowired
    IdempotencyKeyCleanupJob job;
    @Autowired
    PaymentService payments;

    @Test
    void expiresOnlyKeysOlderThanTtl() {
        long wallet = wallet("0.00");
        var draft = PaymentDraft.topUp(wallet, BigDecimal.TEN);
        Payment old = payments.create(draft, "old-key");
        Payment recent = payments.create(draft, "recent-key");
        makeOlder(old.getId(), "31 days");
        makeOlder(recent.getId(), "29 days");

        job.run();

        assertThat(keyOf(old.getId())).isNull();
        assertThat(keyOf(recent.getId())).isEqualTo("recent-key");
        assertThat(payments.create(draft, "recent-key").getId())
                .as("a recent key still deduplicates").isEqualTo(recent.getId());
        assertThat(payments.create(draft, "old-key").getId())
                .as("an expired key no longer does").isNotEqualTo(old.getId());
    }

    @Test
    void expiresKeysInBatchesUntilNoneAreLeft() {
        long wallet = wallet("0.00");
        for (int i = 0; i < 25; i++) {
            makeOlder(payments.create(PaymentDraft.topUp(wallet, BigDecimal.ONE), "k" + i).getId(), "60 days");
        }

        int expired = payments.expireIdempotencyKeys(java.time.Instant.now().minusSeconds(86_400), 10);

        assertThat(expired).isEqualTo(25);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM payment WHERE idempotency_key IS NOT NULL", Long.class))
                .isZero();
    }

    private void makeOlder(long paymentId, String age) {
        jdbc.update("UPDATE payment SET created_at = now() - CAST(? AS interval) WHERE id = ?", age, paymentId);
    }

    private String keyOf(long paymentId) {
        return jdbc.queryForObject("SELECT idempotency_key FROM payment WHERE id = ?", String.class, paymentId);
    }
}
