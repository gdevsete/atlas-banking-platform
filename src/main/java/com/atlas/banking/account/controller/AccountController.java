package com.atlas.banking.account.controller;

import com.atlas.banking.account.dto.AccountResponse;
import com.atlas.banking.account.service.AccountService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping("/me")
    public ResponseEntity<List<AccountResponse>> getMyAccounts(
            Authentication authentication
    ) {
        return ResponseEntity.ok(
                accountService.getMyAccounts(authentication)
        );
    }
}