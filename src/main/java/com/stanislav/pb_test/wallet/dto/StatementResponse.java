package com.stanislav.pb_test.wallet.dto;

import java.util.List;

/** A page of a wallet statement. {@code nextBeforeId} is {@code null} on the last page. */
public record StatementResponse(List<LedgerEntryResponse> entries, Long nextBeforeId) {
}
