package com.stanislav.pb_test.funding.exception;

import org.springframework.http.HttpStatus;

import com.stanislav.pb_test.common.exception.ApiException;

/** A fully paid funding request cannot be suspended. */
public class FundingRequestFullyPaidException extends ApiException {

    public FundingRequestFullyPaidException(long requestId) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, "FUNDING_REQUEST_FULLY_PAID", "Funding request " + requestId + " is fully paid and cannot be suspended");
    }
}
