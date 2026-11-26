package com.stanislav.pb_test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Request validation: every invalid request is rejected with 400 and {@code code = VALIDATION_ERROR}
 * (or {@code MALFORMED_REQUEST}), names the failed field, and creates nothing.
 */
@AutoConfigureMockMvc
class ValidationApiTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void transferToSameWalletIsRejected() throws Exception {
        long wallet = wallet("100.00");

        postJson("/api/payments/transfers", "k1", """
                {"sourceWalletId": %d, "targetWalletId": %d, "amount": 10}""".formatted(wallet, wallet))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("targetWalletId"))
                .andExpect(jsonPath("$.errors[0].message").value("must differ from sourceWalletId"));

        assertThat(paymentCount()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-5", "0.001", "1.001", "123456789012345678"})
    void invalidAmountIsRejected(String amount) throws Exception {
        long wallet = wallet("0.00");

        postJson("/api/payments/top-ups", "k1", """
                {"walletId": %d, "amount": %s}""".formatted(wallet, amount))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("amount"));

        assertThat(paymentCount()).isZero();
    }

    @Test
    void missingFieldsAreAllReported() throws Exception {
        postJson("/api/payments/transfers", "k1", "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(3))
                .andExpect(jsonPath("$.errors[*].field", hasItem("sourceWalletId")))
                .andExpect(jsonPath("$.errors[*].field", hasItem("targetWalletId")))
                .andExpect(jsonPath("$.errors[*].field", hasItem("amount")));
    }

    @Test
    void unknownSortPropertyIsRejected() throws Exception {
        mvc.perform(get("/api/wallets").param("sort", "string"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("sort"));
        mvc.perform(get("/api/funding-requests").param("sort", "id,desc"))
                .andExpect(status().isOk());
    }

    @Test
    void missingWalletIdIsRejected() throws Exception {
        postJson("/api/payments/withdrawals", "k1", """
                {"amount": 10}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("walletId"));
    }

    @Test
    void missingIdempotencyKeyIsRejected() throws Exception {
        long wallet = wallet("0.00");

        mvc.perform(post("/api/payments/top-ups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"walletId": %d, "amount": 10}""".formatted(wallet)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("Idempotency-Key"));
    }

    @Test
    void blankIdempotencyKeyIsRejected() throws Exception {
        long wallet = wallet("0.00");

        postJson("/api/payments/top-ups", "   ", """
                {"walletId": %d, "amount": 10}""".formatted(wallet))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("Idempotency-Key"));
    }

    @Test
    void tooLongIdempotencyKeyIsRejected() throws Exception {
        long wallet = wallet("0.00");

        postJson("/api/payments/top-ups", "k".repeat(101), """
                {"walletId": %d, "amount": 10}""".formatted(wallet))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("Idempotency-Key"));

        assertThat(paymentCount()).isZero();
    }

    @Test
    void idempotencyKeyOfMaxLengthIsAccepted() throws Exception {
        long wallet = wallet("0.00");

        postJson("/api/payments/top-ups", "k".repeat(100), """
                {"walletId": %d, "amount": 10}""".formatted(wallet))
                .andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"\"", "\"   \"", "null"})
    void blankOwnerNameIsRejected(String ownerName) throws Exception {
        postJson("/api/wallets", null, """
                {"ownerName": %s}""".formatted(ownerName))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("ownerName"));
    }

    @Test
    void tooLongOwnerNameIsRejected() throws Exception {
        postJson("/api/wallets", null, """
                {"ownerName": "%s"}""".formatted("a".repeat(201)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("ownerName"));
    }

    @Test
    void malformedJsonIsRejected() throws Exception {
        postJson("/api/payments/top-ups", "k1", "{\"walletId\": 1,")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void wrongTypeIsRejected() throws Exception {
        postJson("/api/payments/top-ups", "k1", """
                {"walletId": "abc", "amount": 10}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    private ResultActions postJson(String url, String idempotencyKey, String json) throws Exception {
        var request = post(url).contentType(MediaType.APPLICATION_JSON).content(json);
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return mvc.perform(request);
    }
}
