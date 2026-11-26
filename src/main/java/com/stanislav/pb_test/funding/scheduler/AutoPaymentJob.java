package com.stanislav.pb_test.funding.scheduler;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.stanislav.pb_test.common.logging.RequestContext;
import com.stanislav.pb_test.funding.dto.DueItem;
import com.stanislav.pb_test.funding.service.FundingRequestService;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

/**
 * Auto mode: creates a payment for every schedule item whose due date has come (including overdue items,
 * e.g. after downtime). It only creates payments; they are confirmed like any other payment.
 * <p>
 * Safe to run on several instances at once: each item is handled in its own transaction under the
 * request lock, and an item that already has a payment is skipped.
 * <p>
 * Disable with {@code app.funding.auto-payments.cron=-}.
 */
@Component
public class AutoPaymentJob {

    private static final Logger log = LoggerFactory.getLogger(AutoPaymentJob.class);

    private final FundingRequestService service;
    private final Clock clock;
    private final int batchSize;
    private final Counter createdPayments;
    private final Counter failedItems;
    /** With virtual threads the scheduler may start a run while the previous one (a long catch-up) is going. */
    private final AtomicBoolean running = new AtomicBoolean();

    AutoPaymentJob(FundingRequestService service, Clock clock, MeterRegistry registry,
                   @Value("${app.funding.auto-payments.batch-size}") int batchSize) {
        this.service = service;
        this.clock = clock;
        this.batchSize = batchSize;
        this.createdPayments = Counter.builder("funding.auto_payments.creations")
                .description("Payments created by the auto mode")
                .register(registry);
        this.failedItems = Counter.builder("funding.auto_payments.failed")
                .description("Schedule items the auto mode failed to create a payment for (retried next run)")
                .register(registry);
    }

    @Scheduled(cron = "${app.funding.auto-payments.cron}", zone = "${app.zone-id}")
    void run() {
        if (!running.compareAndSet(false, true)) {
            log.info("Previous auto-payment run is still in progress, skipping this one");
            return;
        }
        MDC.put(RequestContext.MDC_KEY, "auto-payments-" + UUID.randomUUID());
        try {
            createDuePayments(LocalDate.now(clock));
        } finally {
            MDC.remove(RequestContext.MDC_KEY);
            running.set(false);
        }
    }

    /** @return number of created payments */
    public int createDuePayments(LocalDate today) {
        int created = 0;
        long afterItemId = 0;
        List<DueItem> batch;
        do {
            batch = service.findDueItems(today, afterItemId, batchSize);
            for (DueItem due : batch) {
                if (createPayment(due)) {
                    created++;
                }
                afterItemId = due.itemId();
            }
        } while (batch.size() == batchSize);

        if (created > 0) {
            log.info("Auto mode created {} payment(s) for schedule items due by {}", created, today);
        }
        return created;
    }

    /** One failing item (e.g. lock timeout) must not stop the others; it is retried on the next run. */
    private boolean createPayment(DueItem due) {
        try {
            boolean created = service.createScheduledPayment(due.requestId(), due.itemId()).isPresent();
            if (created) {
                createdPayments.increment();
            }
            return created;
        } catch (RuntimeException e) {
            failedItems.increment();
            log.warn("Could not create payment for schedule item {} of funding request {}",
                    due.itemId(), due.requestId(), e);
            return false;
        }
    }
}
