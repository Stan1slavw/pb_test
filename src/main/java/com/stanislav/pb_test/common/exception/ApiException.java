package com.stanislav.pb_test.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Base for all expected business errors. Each subclass fixes its HTTP status and a stable,
 * machine-readable {@code code} that clients can rely on instead of parsing the message.
 */
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    protected ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }
}
