package com.atlas.banking.account.service;

import com.atlas.banking.account.dto.AccountResponse;
import com.atlas.banking.account.entity.Account;
import com.atlas.banking.account.repository.AccountBalanceProjection;
import com.atlas.banking.account.repository.AccountRepository;
import com.atlas.banking.auth.entity.User;
import com.atlas.banking.auth.repository.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final UserRepository userRepository;

    public AccountService(
            AccountRepository accountRepository,
            UserRepository userRepository
    ) {
        this.accountRepository = accountRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> getMyAccounts(Authentication authentication) {

        User user = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() ->
                        new IllegalStateException("Authenticated user not found.")
                );

        List<Account> accounts = accountRepository.findAllByCustomerId(
                user.getCustomer().getId()
        );

        return accounts.stream()
                .map(this::toResponse)
                .toList();
    }

    private AccountResponse toResponse(Account account) {

        AccountBalanceProjection projection =
                accountRepository.findBalanceByAccountId(account.getId())
                        .orElse(null);

        BigDecimal balance = projection != null
                ? projection.getBalance()
                : BigDecimal.ZERO;

        return new AccountResponse(
                account.getId(),
                account.getAgency(),
                account.getAccountNumber(),
                account.getAccountType(),
                account.getCurrency(),
                account.getStatus(),
                balance
        );
    }
}