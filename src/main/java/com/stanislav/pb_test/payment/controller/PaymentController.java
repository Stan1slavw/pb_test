package com.stanislav.pb_test.payment.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.stanislav.pb_test.payment.dto.PaymentDraft;
import com.stanislav.pb_test.payment.dto.PaymentResponse;
import com.stanislav.pb_test.payment.dto.TopUpRequest;
import com.stanislav.pb_test.payment.dto.TransferRequest;
import com.stanislav.pb_test.payment.dto.WithdrawalRequest;
import com.stanislav.pb_test.payment.service.PaymentService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

/**
 * Creating a payment requires an {@code Idempotency-Key} header: a client that did not get a response
 * (timeout, dropped connection) retries with the same key and gets the same payment back.
 */
@Tag(name = "Payments")
@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {

    private static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final PaymentService paymentService;

    @PostMapping("/top-ups")
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentResponse topUp(@RequestHeader(IDEMPOTENCY_KEY) @NotBlank @Size(max = 100) String key,
                                 @Valid @RequestBody TopUpRequest request) {
        var draft = PaymentDraft.topUp(request.walletId(), request.amount());
        return PaymentResponse.from(paymentService.create(draft, key));
    }

    @PostMapping("/withdrawals")
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentResponse withdraw(@RequestHeader(IDEMPOTENCY_KEY) @NotBlank @Size(max = 100) String key,
                                    @Valid @RequestBody WithdrawalRequest request) {
        var draft = PaymentDraft.withdrawal(request.walletId(), request.amount());
        return PaymentResponse.from(paymentService.create(draft, key));
    }

    @PostMapping("/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentResponse transfer(@RequestHeader(IDEMPOTENCY_KEY) @NotBlank @Size(max = 100) String key,
                                    @Valid @RequestBody TransferRequest request) {
        var draft = PaymentDraft.transfer(request.sourceWalletId(), request.targetWalletId(), request.amount());
        return PaymentResponse.from(paymentService.create(draft, key));
    }

    @Operation(summary = "Confirm a payment: only now the money moves",
            description = "Idempotent: confirming a posted payment changes nothing. 422 if the source wallet "
                    + "has insufficient funds or the funding request of the payment is suspended.")
    @PostMapping("/{id}/confirm")
    public PaymentResponse confirm(@PathVariable long id) {
        return PaymentResponse.from(paymentService.confirm(id));
    }

    @GetMapping("/{id}")
    public PaymentResponse get(@PathVariable long id) {
        return PaymentResponse.from(paymentService.get(id));
    }
}
