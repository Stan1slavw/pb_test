package com.stanislav.pb_test.wallet.controller;

import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.stanislav.pb_test.wallet.dto.CreateWalletRequest;
import com.stanislav.pb_test.wallet.dto.LedgerEntryResponse;
import com.stanislav.pb_test.wallet.dto.StatementResponse;
import com.stanislav.pb_test.wallet.dto.WalletResponse;
import com.stanislav.pb_test.wallet.service.WalletService;

import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;

@Tag(name = "Wallets")
@RestController
@RequestMapping("/api/wallets")
@RequiredArgsConstructor
public class WalletController {

    private final WalletService walletService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WalletResponse create(@Valid @RequestBody CreateWalletRequest request) {
        return WalletResponse.from(walletService.create(request.ownerName()));
    }

    @GetMapping("/{id}")
    public WalletResponse get(@PathVariable long id) {
        return WalletResponse.from(walletService.get(id));
    }

    @GetMapping
    public PagedModel<WalletResponse> list(@ParameterObject Pageable pageable) {
        return new PagedModel<>(walletService.list(pageable).map(WalletResponse::from));
    }

    /**
     * Keyset pagination: a busy wallet collects millions of entries over the years, and page/offset with
     * a total count would get slower with every page.
     */
    @Operation(summary = "Wallet statement: every balance change, newest first",
            description = "For the next page pass nextBeforeId of the previous response as beforeId.")
    @GetMapping("/{id}/entries")
    public StatementResponse entries(@PathVariable long id,
                                     @RequestParam(required = false) @Min(1) Long beforeId,
                                     @RequestParam(defaultValue = "50") @Min(1) @Max(500) int size) {
        var entries = walletService.entries(id, beforeId, size).stream().map(LedgerEntryResponse::from).toList();
        Long nextBeforeId = entries.size() == size ? entries.get(entries.size() - 1).id() : null;
        return new StatementResponse(entries, nextBeforeId);
    }
}
