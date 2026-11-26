package com.stanislav.pb_test.funding.dto;

import java.time.Instant;
import java.util.List;

import com.stanislav.pb_test.funding.entity.FundingRequest;
import com.stanislav.pb_test.funding.entity.FundingRequestStatus;

public record FundingRequestResponse(long id, long sourceWalletId, long targetWalletId, FundingRequestStatus status,
                                     Instant updatedAt, List<ScheduleItemResponse> schedule) {

    /** The request must be loaded together with its schedule items. */
    public static FundingRequestResponse from(FundingRequest request) {
        return new FundingRequestResponse(request.getId(), request.getSourceWalletId(), request.getTargetWalletId(),
                request.getStatus(), request.getUpdatedAt(),
                request.getItems().stream().map(ScheduleItemResponse::from).toList());
    }
}
