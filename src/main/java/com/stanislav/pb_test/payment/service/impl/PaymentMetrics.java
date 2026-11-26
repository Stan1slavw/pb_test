package com.stanislav.pb_test.payment.service.impl;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.stanislav.pb_test.payment.entity.PaymentType;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;

/**
 * Business metrics of payments, exported at /actuator/prometheus.
 * Created and posted payments are counted only once their transaction commits, so rolled-back work
 * (a lost race, a failed outer transaction) is not counted.
 */
@Component
@RequiredArgsConstructor
class PaymentMetrics {

    private final MeterRegistry registry;

    void created(PaymentType type) {
        afterCommit(() -> registry.counter("payments.creations", "type", type.name()).increment());
    }

    void posted(PaymentType type) {
        afterCommit(() -> registry.counter("payments.posted", "type", type.name()).increment());
    }

    /** A confirmation rejected by a business rule, e.g. INSUFFICIENT_FUNDS or FUNDING_REQUEST_SUSPENDED. */
    void confirmationRejected(String code) {
        registry.counter("payments.confirmation.rejected", "code", code).increment();
    }

    void idempotencyKeysExpired(int count) {
        registry.counter("payments.idempotency_keys.expired").increment(count);
    }

    private static void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}
