package com.stanislav.pb_test.funding.exception;

import org.springframework.http.HttpStatus;

import com.stanislav.pb_test.common.exception.ApiException;

/** Payments of a suspended funding request can be neither created nor confirmed. */
public class FundingRequestSuspendedException extends ApiException {

    public FundingRequestSuspendedException(long requestId) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, "FUNDING_REQUEST_SUSPENDED", "Funding request " + requestId + " is suspended");
    }
}
