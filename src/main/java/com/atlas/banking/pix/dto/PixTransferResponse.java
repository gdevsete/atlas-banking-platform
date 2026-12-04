package com.atlas.banking.pix.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record PixTransferResponse(
        UUID transferId,
        UUID transactionId,
        String endToEndId,
        String status,
        BigDecimal amount,
        String description,
        String sourceAccountNumber,
        String destinationAccountNumber,
        OffsetDateTime createdAt,
        BigDecimal sourceBalance
) {
}
