package com.atlas.banking.customer.dto;

import com.atlas.banking.common.enums.AccountStatus;
import com.atlas.banking.common.enums.AccountType;

import java.util.UUID;

public record CustomerRegistrationResponse(
        UUID customerId,
        String fullName,
        String email,
        UUID accountId,
        String agency,
        String accountNumber,
        AccountType accountType,
        AccountStatus accountStatus
) {
}