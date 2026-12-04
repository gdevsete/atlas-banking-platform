package com.atlas.banking.pix.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PixKeyRequest(
        @NotBlank String keyType,
        @Size(max = 255) String keyValue,
        @Size(max = 20) String accountNumber
) {
}
