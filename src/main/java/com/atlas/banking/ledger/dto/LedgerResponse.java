package com.atlas.banking.ledger.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record LedgerResponse(
        UUID transactionId,
        String transactionType,
        String status,
        BigDecimal amount,
        BigDecimal balance,
        String description,
        OffsetDateTime createdAt
) {
}