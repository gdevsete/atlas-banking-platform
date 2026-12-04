package com.atlas.banking.pix.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record PixKeyResponse(
        UUID id,
        String keyType,
        String keyValue,
        String status,
        String accountNumber,
        OffsetDateTime createdAt
) {
}
