package com.stanislav.pb_test.common.config;

import java.time.Duration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.retry.RetryListener;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryState;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.core.retry.Retryable;
import org.springframework.dao.PessimisticLockingFailureException;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

@Configuration
public class ResilienceConfig {

    /**
     * Retries a whole transaction that lost a lock race (lock timeout or deadlock). Must wrap the transaction,
     * never run inside it: PostgreSQL aborts a transaction after such an error.
     * Few, short, jittered retries: enough to ride out a burst on a hot wallet without turning
     * an overload into a retry storm. If they do not help, the client gets 503 with Retry-After.
     */
    @Bean
    RetryTemplate transientFailureRetry(MeterRegistry registry) {
        RetryPolicy policy = RetryPolicy.builder()
                .includes(PessimisticLockingFailureException.class)
                .maxRetries(2)
                .delay(Duration.ofMillis(50))
                .jitter(Duration.ofMillis(25))
                .multiplier(2)
                .build();
        RetryTemplate retry = new RetryTemplate(policy);
        Counter retries = Counter.builder("db.transient_failures.retried")
                .description("Transactions retried after a lock timeout or deadlock")
                .register(registry);
        retry.setRetryListener(new RetryListener() {
            @Override
            public void beforeRetry(RetryPolicy retryPolicy, Retryable<?> retryable, RetryState state) {
                retries.increment();
            }
        });
        return retry;
    }
}
