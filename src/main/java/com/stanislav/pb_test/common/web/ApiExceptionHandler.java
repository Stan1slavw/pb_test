package com.stanislav.pb_test.common.web;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import com.stanislav.pb_test.common.exception.ApiException;
import com.stanislav.pb_test.common.logging.RequestContext;

/**
 * Maps exceptions to RFC 9457 problem responses with an extra {@code code} property.
 * Framework errors (validation, malformed JSON, missing headers) are handled by the
 * {@link ResponseEntityExceptionHandler} base class.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);
    private static final String RETRY_AFTER_SECONDS = "1";

    @ExceptionHandler(ApiException.class)
    ProblemDetail apiException(ApiException e) {
        return problem(e.status(), e.code(), e.getMessage());
    }

    /** {@code ?sort=} names a field the resource does not have. */
    @ExceptionHandler(PropertyReferenceException.class)
    ProblemDetail unknownSortProperty(PropertyReferenceException e) {
        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Validation failure");
        problem.setProperty("errors", List.of(new FieldViolation("sort", "unknown property '" + e.getPropertyName() + "'")));
        return problem;
    }

    /** A constraint the application did not pre-check (e.g. a race between two inserts). */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail dataIntegrity(DataIntegrityViolationException e) {
        log.warn("Data integrity violation", e);
        return problem(HttpStatus.CONFLICT, "CONFLICT", "Request conflicts with the current state of data");
    }

    /**
     * Overload or contention: lock timeout or deadlock (already retried inside the service), statement timeout,
     * or no free database connection within the pool timeout. Transient, so the client may safely retry —
     * creation is idempotent and confirmation is a no-op when repeated.
     */
    @ExceptionHandler({PessimisticLockingFailureException.class, QueryTimeoutException.class,
            CannotCreateTransactionException.class})
    ResponseEntity<ProblemDetail> transientFailure(RuntimeException e) {
        log.warn("Transient database failure: {}", e.toString());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS)
                .body(problem(HttpStatus.SERVICE_UNAVAILABLE, "RESOURCE_BUSY", "Resource is busy, please retry the request"));
    }

    /**
     * Everything else is a bug on our side, including IllegalArgumentException / IllegalStateException
     * from internal invariants: client input is rejected earlier by validation with a 400. The message
     * stays in the log and never reaches the client.
     */
    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception e) {
        log.error("Unexpected error", e);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Internal error");
    }

    /**
     * Framework errors (validation, malformed JSON, missing header, unknown route...) go through here:
     * they get the same {@code code} property as business errors, and validation errors list every
     * failed rule in {@code errors}.
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
                                                             HttpStatusCode statusCode, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem) {
            problem.setProperty("code", frameworkErrorCode(ex, statusCode));
            withRequestId(problem);
            List<FieldViolation> violations = violations(ex);
            if (!violations.isEmpty()) {
                problem.setProperty("errors", violations);
            }
        }
        return response;
    }

    private static String frameworkErrorCode(Exception ex, HttpStatusCode status) {
        if (ex instanceof MethodArgumentNotValidException
                || ex instanceof HandlerMethodValidationException
                || ex instanceof MissingRequestHeaderException) {
            return "VALIDATION_ERROR";
        }
        if (ex instanceof HttpMessageNotReadableException) {
            return "MALFORMED_REQUEST";
        }
        HttpStatus known = HttpStatus.resolve(status.value());
        return known != null ? known.name() : "HTTP_" + status.value();
    }

    private static List<FieldViolation> violations(Exception ex) {
        if (ex instanceof MethodArgumentNotValidException e) {
            // request body: field errors, including class-level constraints reported on a field
            return e.getBindingResult().getFieldErrors().stream()
                    .map(error -> new FieldViolation(error.getField(), error.getDefaultMessage()))
                    .toList();
        }
        if (ex instanceof HandlerMethodValidationException e) {
            // a controller with constrained parameters (the Idempotency-Key header) is validated as a whole:
            // a @Valid body comes as ParameterErrors with field errors, a simple parameter as plain errors
            return e.getParameterValidationResults().stream()
                    .flatMap(result -> result instanceof ParameterErrors body
                            ? body.getFieldErrors().stream()
                                    .map(error -> new FieldViolation(error.getField(), error.getDefaultMessage()))
                            : result.getResolvableErrors().stream()
                                    .map(error -> new FieldViolation(parameterName(result.getMethodParameter()),
                                            error.getDefaultMessage())))
                    .toList();
        }
        if (ex instanceof MissingRequestHeaderException e) {
            return List.of(new FieldViolation(e.getHeaderName(), "is required"));
        }
        return List.of();
    }

    /** Header parameters are reported by header name, so clients see "Idempotency-Key", not "key". */
    private static String parameterName(MethodParameter parameter) {
        RequestHeader header = parameter.getParameterAnnotation(RequestHeader.class);
        if (header != null && !header.name().isEmpty()) {
            return header.name();
        }
        return parameter.getParameterName();
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return withRequestId(problem);
    }

    /** Lets a client quote the id of a failed request, so support can find it in the logs. */
    private static ProblemDetail withRequestId(ProblemDetail problem) {
        String requestId = MDC.get(RequestContext.MDC_KEY);
        if (requestId != null) {
            problem.setProperty("requestId", requestId);
        }
        return problem;
    }
}
