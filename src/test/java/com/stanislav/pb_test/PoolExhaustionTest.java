package com.stanislav.pb_test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Load shedding: when every database connection is busy, a request waits at most the pool timeout
 * and then gets a fast, retriable 503 instead of piling up (important with virtual threads,
 * where there is no thread pool limiting concurrent requests).
 */
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.hikari.maximum-pool-size=2",
        "spring.datasource.hikari.connection-timeout=250"})
class PoolExhaustionTest extends IntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    DataSource dataSource;

    @Test
    void requestGets503WhenNoConnectionIsAvailable() throws Exception {
        long wallet = wallet("1.00");
        List<Connection> taken = new ArrayList<>();
        try {
            for (int i = 0; i < 2; i++) {
                taken.add(dataSource.getConnection());
            }

            mvc.perform(get("/api/wallets/" + wallet))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(header().string("Retry-After", "1"))
                    .andExpect(jsonPath("$.code").value("RESOURCE_BUSY"));
        } finally {
            for (Connection connection : taken) {
                connection.close();
            }
        }

        mvc.perform(get("/api/wallets/" + wallet)).andExpect(status().isOk());
    }
}
