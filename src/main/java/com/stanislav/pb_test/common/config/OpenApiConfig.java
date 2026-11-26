package com.stanislav.pb_test.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;

/**
 * API description at /v3/api-docs, Swagger UI at /swagger-ui.html. Endpoints, request schemas and their
 * validation rules are derived from the controllers; only what cannot be derived is written here.
 */
@Configuration
class OpenApiConfig {

    private static final String DESCRIPTION = """
            Wallets, two-step payments (create, then confirm) and funding requests with scheduled payments.

            **Errors** are RFC 9457 problem details (`application/problem+json`) with a stable machine-readable \
            `code` and the `requestId` of the failed request:
            `400` invalid request (`errors` lists every violated rule), `404` not found, \
            `409` conflict (idempotency key used for another payment, schedule item already has a payment created by the auto mode), \
            `422` business rule violated (insufficient funds, request suspended), \
            `503` resource busy — comes with `Retry-After`, the request can be safely repeated.

            **Idempotency**: payment creation requires an `Idempotency-Key` header; repeating a request with \
            the same key returns the same payment with the same status code. Confirmation is idempotent by itself.
            """;

    @Bean
    OpenAPI walletServiceApi() {
        return new OpenAPI().info(new Info()
                .title("Wallet service API")
                .version("1.0")
                .description(DESCRIPTION));
    }
}
