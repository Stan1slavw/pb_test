package com.stanislav.pb_test.funding.dto;

import com.stanislav.pb_test.funding.entity.FundingRequest;
import com.stanislav.pb_test.funding.entity.FundingRequestStatus;

/** List item: a funding request without its schedule. */
public record FundingRequestSummary(long id, long sourceWalletId, long targetWalletId, FundingRequestStatus status) {

    public static FundingRequestSummary from(FundingRequest request) {
        return new FundingRequestSummary(request.getId(), request.getSourceWalletId(),
                request.getTargetWalletId(), request.getStatus());
    }
}
