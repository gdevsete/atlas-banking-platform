package com.atlas.banking.account.dto;

import com.atlas.banking.common.enums.AccountStatus;
import com.atlas.banking.common.enums.AccountType;

import java.math.BigDecimal;
import java.util.UUID;

public record AccountResponse(
        UUID accountId,
        String agency,
        String accountNumber,
        AccountType accountType,
        String currency,
        AccountStatus status,
        BigDecimal balance
) {
}