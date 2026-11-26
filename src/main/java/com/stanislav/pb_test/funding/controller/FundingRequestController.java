package com.stanislav.pb_test.funding.controller;

import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.stanislav.pb_test.funding.dto.FundingRequestResponse;
import com.stanislav.pb_test.funding.dto.FundingRequestSummary;
import com.stanislav.pb_test.funding.service.FundingRequestService;
import com.stanislav.pb_test.payment.dto.PaymentResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "Funding requests")
@RestController
@RequestMapping("/api/funding-requests")
@RequiredArgsConstructor
public class FundingRequestController {

    private final FundingRequestService service;

    @GetMapping
    public PagedModel<FundingRequestSummary> list(@ParameterObject Pageable pageable) {
        return new PagedModel<>(service.list(pageable).map(FundingRequestSummary::from));
    }

    @GetMapping("/{id}")
    public FundingRequestResponse get(@PathVariable long id) {
        return FundingRequestResponse.from(service.get(id));
    }

    @Operation(summary = "Suspend the request",
            description = "Its payments can be neither created nor confirmed while suspended. Idempotent. "
                    + "A fully paid request cannot be suspended (422).")
    @PostMapping("/{id}/suspend")
    public FundingRequestResponse suspend(@PathVariable long id) {
        return FundingRequestResponse.from(service.suspend(id));
    }

    @Operation(summary = "Resume a suspended request",
            description = "The status is restored from the paid items. Idempotent.")
    @PostMapping("/{id}/resume")
    public FundingRequestResponse resume(@PathVariable long id) {
        return FundingRequestResponse.from(service.resume(id));
    }

    @Operation(summary = "Manual mode: create the payment for a schedule item",
            description = "Allowed before the item's due date. The payment is confirmed as any other payment. "
                    + "Repeating the request returns the same payment; 409 if the auto mode already created one.")
    @PostMapping("/{id}/items/{itemId}/payment")
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentResponse createPayment(@PathVariable long id, @PathVariable long itemId) {
        return PaymentResponse.from(service.createManualPayment(id, itemId));
    }
}
