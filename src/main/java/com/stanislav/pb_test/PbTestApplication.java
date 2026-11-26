package com.stanislav.pb_test;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class PbTestApplication {

    public static void main(String[] args) {
        SpringApplication.run(PbTestApplication.class, args);
    }
}
