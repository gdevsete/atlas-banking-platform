package com.atlas.banking.account.repository;

import java.math.BigDecimal;

public interface AccountBalanceProjection {
    BigDecimal getBalance();
}