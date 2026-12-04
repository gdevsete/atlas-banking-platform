package com.atlas.banking.ledger.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record StatementEntryResponse(
        UUID transactionId,
        String transactionType,
        String entryType,
        String status,
        BigDecimal amount,
        String description,
        OffsetDateTime createdAt
) {
}