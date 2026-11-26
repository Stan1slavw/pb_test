package com.stanislav.pb_test.common.logging;

/**
 * Logging context shared by HTTP requests and background jobs: every log line carries the id of the
 * request or job run it belongs to (see {@code logging.pattern.correlation}).
 */
public final class RequestContext {

    public static final String MDC_KEY = "requestId";

    private RequestContext() {
    }
}
