package com.stanislav.pb_test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import com.stanislav.pb_test.funding.scheduler.AutoPaymentJob;
import com.stanislav.pb_test.payment.dto.PaymentDraft;
import com.stanislav.pb_test.payment.service.PaymentService;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.transaction.support.TransactionTemplate;

/** Request correlation ids and business metrics. */
@AutoConfigureMockMvc
class ObservabilityTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    MeterRegistry registry;
    @Autowired
    PaymentService payments;
    @Autowired
    AutoPaymentJob autoPaymentJob;
    @Autowired
    TransactionTemplate transaction;

    @Test
    void incomingRequestIdIsReturned() throws Exception {
        mvc.perform(get("/api/wallets").header("X-Request-Id", "gateway-42"))
                .andExpect(header().string("X-Request-Id", "gateway-42"));
    }

    @Test
    void requestIdIsGeneratedWhenMissingOrMalformed() throws Exception {
        String uuid = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
        String generated = mvc.perform(get("/api/wallets"))
                .andReturn().getResponse().getHeader("X-Request-Id");
        String replaced = mvc.perform(get("/api/wallets").header("X-Request-Id", "bad id\nwith newline"))
                .andReturn().getResponse().getHeader("X-Request-Id");

        assertThat(generated).matches(uuid);
        assertThat(replaced).matches(uuid);
    }

    @Test
    void errorResponseCarriesRequestId() throws Exception {
        mvc.perform(get("/api/wallets/42").header("X-Request-Id", "trace-me"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.requestId").value("trace-me"));
        mvc.perform(post("/api/payments/top-ups").header("X-Request-Id", "trace-me-too"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.requestId").value("trace-me-too"));
    }

    @Test
    void paymentMetricsAreCounted() {
        long wallet = wallet("1.00");
        double createdBefore = count("payments.creations", "type", "WITHDRAWAL");
        double postedBefore = count("payments.posted", "type", "WITHDRAWAL");
        double rejectedBefore = count("payments.confirmation.rejected", "code", "INSUFFICIENT_FUNDS");

        long ok = payments.create(PaymentDraft.withdrawal(wallet, new BigDecimal("1.00")), "k1").getId();
        long tooMuch = payments.create(PaymentDraft.withdrawal(wallet, new BigDecimal("5.00")), "k2").getId();
        payments.confirm(ok);
        try {
            payments.confirm(tooMuch);
        } catch (RuntimeException expected) {
            // insufficient funds
        }

        assertThat(count("payments.creations", "type", "WITHDRAWAL")).isEqualTo(createdBefore + 2);
        assertThat(count("payments.posted", "type", "WITHDRAWAL")).isEqualTo(postedBefore + 1);
        assertThat(count("payments.confirmation.rejected", "code", "INSUFFICIENT_FUNDS")).isEqualTo(rejectedBefore + 1);
    }

    @Test
    void rolledBackPaymentIsNotCounted() {
        long wallet = wallet("0.00");
        double before = count("payments.creations", "type", "TOP_UP");

        transaction.executeWithoutResult(status -> {
            payments.create(PaymentDraft.topUp(wallet, new BigDecimal("1.00")));
            status.setRollbackOnly();
        });

        assertThat(paymentCount()).isZero();
        assertThat(count("payments.creations", "type", "TOP_UP")).isEqualTo(before);
    }

    @Test
    void autoModeMetricsAreCounted() {
        long request = fundingRequest(wallet("100.00"), wallet("0.00"));
        scheduleItem(request, LocalDate.of(2026, 1, 1), "10.00");
        double before = registry.counter("funding.auto_payments.creations").count();

        autoPaymentJob.createDuePayments(LocalDate.of(2026, 1, 1));

        assertThat(registry.counter("funding.auto_payments.creations").count()).isEqualTo(before + 1);
    }

    private double count(String name, String tag, String value) {
        return registry.counter(name, tag, value).count();
    }
}
