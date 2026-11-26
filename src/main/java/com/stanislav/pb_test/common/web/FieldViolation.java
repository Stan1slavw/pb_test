package com.stanislav.pb_test.common.web;

/** One failed validation rule in a 400 response: which field (or header) and why. */
public record FieldViolation(String field, String message) {
}
