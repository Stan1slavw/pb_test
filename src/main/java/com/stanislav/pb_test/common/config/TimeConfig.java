package com.stanislav.pb_test.common.config;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TimeConfig {

    /**
     * Business time zone: decides which calendar day "today" is for payment schedules.
     * Ticks in microseconds, the precision PostgreSQL stores, so a value reads back exactly as written.
     */
    @Bean
    Clock clock(@Value("${app.zone-id}") ZoneId zoneId) {
        return Clock.tick(Clock.system(zoneId), Duration.ofNanos(1_000));
    }
}
