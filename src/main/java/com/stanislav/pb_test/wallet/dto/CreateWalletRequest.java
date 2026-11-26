package com.stanislav.pb_test.wallet.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateWalletRequest(@NotBlank @Size(max = 200) String ownerName) {
}
