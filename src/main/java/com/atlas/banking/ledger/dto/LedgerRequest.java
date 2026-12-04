package com.atlas.banking.ledger.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record LedgerRequest(

        @NotBlank(message = "Account number is required.")
        String accountNumber,

        @NotNull(message = "Amount is required.")
        @DecimalMin(value = "0.01", message = "Amount must be at least BRL 0.01.")
        @Digits(integer = 17, fraction = 2, message = "Invalid monetary amount.")
        BigDecimal amount,

        @Size(max = 255, message = "Description must be 255 characters or fewer.")
        String description

) {
}
