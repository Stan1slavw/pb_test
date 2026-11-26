package com.stanislav.pb_test.payment.scheduler;

import java.time.Clock;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.stanislav.pb_test.payment.service.PaymentService;

/**
 * Expires idempotency keys older than {@code app.payments.idempotency-keys.ttl}. A client retries within
 * seconds or minutes, not months; keeping keys forever only grows the unique index.
 * Safe on several instances at once (SKIP LOCKED, clearing a key twice is a no-op).
 * Disable with {@code app.payments.idempotency-keys.cleanup-cron=-}.
 */
@Component
public class IdempotencyKeyCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyKeyCleanupJob.class);

    private final PaymentService paymentService;
    private final Clock clock;
    private final Duration ttl;
    private final int batchSize;

    IdempotencyKeyCleanupJob(PaymentService paymentService, Clock clock,
                             @Value("${app.payments.idempotency-keys.ttl}") Duration ttl,
                             @Value("${app.payments.idempotency-keys.batch-size}") int batchSize) {
        this.paymentService = paymentService;
        this.clock = clock;
        this.ttl = ttl;
        this.batchSize = batchSize;
    }

    @Scheduled(cron = "${app.payments.idempotency-keys.cleanup-cron}", zone = "${app.zone-id}")
    public void run() {
        int expired = paymentService.expireIdempotencyKeys(clock.instant().minus(ttl), batchSize);
        if (expired > 0) {
            log.info("Expired {} idempotency key(s) older than {}", expired, ttl);
        }
    }
}
