package com.atlas.banking.pix.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record PixChargeResponse(
        UUID id,
        BigDecimal amount,
        String description,
        String payload,
        String status,
        OffsetDateTime expiresAt,
        OffsetDateTime createdAt,
        String qrCodeUrl
) {
}
