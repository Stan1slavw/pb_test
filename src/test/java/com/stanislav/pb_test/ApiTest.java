package com.stanislav.pb_test;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * HTTP contract: status codes and error mapping.
 * Request validation is covered by {@link ValidationApiTest}, business logic by the service tests.
 */
@AutoConfigureMockMvc
class ApiTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;

    @Test
    void createAndConfirmTransfer() throws Exception {
        long source = wallet("100.00");
        long target = wallet("0.00");

        mvc.perform(post("/api/payments/transfers")
                        .header("Idempotency-Key", "abc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sourceWalletId": %d, "targetWalletId": %d, "amount": 25.50}""".formatted(source, target)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.id").value(1));

        mvc.perform(post("/api/payments/1/confirm"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("POSTED"));

        mvc.perform(get("/api/wallets/" + target))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(25.50));
    }

    @Test
    void insufficientFundsIsUnprocessable() throws Exception {
        long wallet = wallet("5.00");
        mvc.perform(post("/api/payments/withdrawals")
                        .header("Idempotency-Key", "w1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"walletId": %d, "amount": 10}""".formatted(wallet)))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/payments/1/confirm"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"))
                .andExpect(jsonPath("$.detail").value("Insufficient funds in wallet " + wallet));
    }

    @Test
    void unknownResourcesAreNotFoundWithSpecificCode() throws Exception {
        mvc.perform(get("/api/wallets/42"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("WALLET_NOT_FOUND"));
        mvc.perform(post("/api/payments/42/confirm"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PAYMENT_NOT_FOUND"));
        mvc.perform(post("/api/funding-requests/42/items/1/payment"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("FUNDING_REQUEST_NOT_FOUND"));
    }

    @Test
    void walletStatementShowsPostedPayments() throws Exception {
        long wallet = wallet("10.00");
        mvc.perform(post("/api/payments/top-ups")
                        .header("Idempotency-Key", "t1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"walletId": %d, "amount": 2.50}""".formatted(wallet)))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/payments/1/confirm")).andExpect(status().isOk());

        mvc.perform(get("/api/wallets/" + wallet + "/entries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries[0].paymentId").value(1))
                .andExpect(jsonPath("$.entries[0].entryType").value("CREDIT"))
                .andExpect(jsonPath("$.entries[0].balanceAfter").value(12.50))
                .andExpect(jsonPath("$.entries[1].kind").value("OPENING"))
                .andExpect(jsonPath("$.nextBeforeId").doesNotExist());
    }

    @Test
    void statementIsPagedByKeyset() throws Exception {
        long wallet = wallet("10.00");
        for (int i = 1; i <= 3; i++) {
            mvc.perform(post("/api/payments/top-ups")
                    .header("Idempotency-Key", "t" + i)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"walletId": %d, "amount": 1.00}""".formatted(wallet)));
            mvc.perform(post("/api/payments/" + i + "/confirm")).andExpect(status().isOk());
        }
        String url = "/api/wallets/" + wallet + "/entries";

        // 4 entries: opening + 3 top-ups, newest first, pages of 3
        String firstPage = mvc.perform(get(url).param("size", "3"))
                .andExpect(jsonPath("$.entries.length()").value(3))
                .andExpect(jsonPath("$.entries[0].balanceAfter").value(13.00))
                .andReturn().getResponse().getContentAsString();
        String nextBeforeId = firstPage.replaceAll(".*\"nextBeforeId\":(\\d+).*", "$1");

        mvc.perform(get(url).param("size", "3").param("beforeId", nextBeforeId))
                .andExpect(jsonPath("$.entries.length()").value(1))
                .andExpect(jsonPath("$.entries[0].kind").value("OPENING"))
                .andExpect(jsonPath("$.nextBeforeId").doesNotExist());
        mvc.perform(get(url).param("size", "0")).andExpect(status().isBadRequest());
    }

    @Test
    void fundingRequestManualPaymentIsIdempotent() throws Exception {
        long request = fundingRequest(wallet("100.00"), wallet("0.00"));
        long item = scheduleItem(request, LocalDate.now().plusDays(10), "40.00");
        String url = "/api/funding-requests/%d/items/%d/payment".formatted(request, item);

        mvc.perform(post(url))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.amount").value(40.00));
        // a client retrying after a timeout gets its payment back, not a conflict
        mvc.perform(post(url))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1));

        mvc.perform(get("/api/funding-requests/" + request))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.schedule[0].paymentOrigin").value("MANUAL"));
    }

    @Test
    void suspendedFundingRequestRejectsPayments() throws Exception {
        long request = fundingRequest(wallet("100.00"), wallet("0.00"));
        long item = scheduleItem(request, LocalDate.now(), "40.00");

        mvc.perform(post("/api/funding-requests/" + request + "/suspend"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));
        mvc.perform(post("/api/funding-requests/%d/items/%d/payment".formatted(request, item)))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void suspendAndResumeReturnTheSchedule() throws Exception {
        long request = fundingRequest(wallet("100.00"), wallet("0.00"));
        scheduleItem(request, LocalDate.now().plusDays(10), "40.00");

        mvc.perform(post("/api/funding-requests/" + request + "/suspend"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.schedule.length()").value(1));
        mvc.perform(post("/api/funding-requests/" + request + "/resume"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.schedule.length()").value(1));
    }

    @Test
    void openApiDescribesTheEndpoints() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("Wallet service API"))
                .andExpect(jsonPath("$.paths['/api/payments/{id}/confirm'].post.summary").exists())
                .andExpect(jsonPath("$.paths['/api/payments/transfers'].post.parameters[0].name")
                        .value("Idempotency-Key"))
                // paging as separate optional query parameters, not one required "pageable" object
                .andExpect(jsonPath("$.paths['/api/wallets'].get.parameters[*].name",
                        containsInAnyOrder("page", "size", "sort")));
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }
}
