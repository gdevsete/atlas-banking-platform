package com.atlas.banking.customer.dto;

import com.atlas.banking.common.enums.CustomerStatus;

import java.time.LocalDate;
import java.util.UUID;

public record CustomerProfileResponse(
        UUID customerId,
        String fullName,
        String email,
        String phone,
        LocalDate birthDate,
        CustomerStatus status
) {
}
