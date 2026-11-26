package com.stanislav.pb_test.funding.exception;

import org.springframework.http.HttpStatus;

import com.stanislav.pb_test.common.exception.ApiException;

/** The funding request does not exist. */
public class FundingRequestNotFoundException extends ApiException {

    public FundingRequestNotFoundException(long requestId) {
        super(HttpStatus.NOT_FOUND, "FUNDING_REQUEST_NOT_FOUND", "Funding request " + requestId + " not found");
    }
}
