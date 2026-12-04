package com.atlas.banking.pix.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Deprecated
public record PixPaymentRequest(
        @NotBlank @Size(max = 500) String payload,
        @Size(max = 20) String sourceAccountNumber
) {
}
