package com.stanislav.pb_test.funding.dto;

/** A schedule item the auto-payment job should create a payment for. */
public record DueItem(long requestId, long itemId) {
}
