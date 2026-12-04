package com.atlas.banking.ledger.controller;

import com.atlas.banking.ledger.dto.LedgerRequest;
import com.atlas.banking.ledger.dto.LedgerResponse;
import com.atlas.banking.ledger.dto.StatementEntryResponse;
import com.atlas.banking.ledger.service.LedgerService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/ledger")
public class LedgerController {

    private final LedgerService ledgerService;

    public LedgerController(LedgerService ledgerService) {
        this.ledgerService = ledgerService;
    }

    @PostMapping("/deposits")
    public ResponseEntity<LedgerResponse> deposit(
            Authentication authentication,
            @Valid @RequestBody LedgerRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ledgerService.deposit(
                        authentication.getName(),
                        request,
                        idempotencyKey
                )
        );
    }

    @PostMapping("/withdrawals")
    public ResponseEntity<LedgerResponse> withdrawal(
            Authentication authentication,
            @Valid @RequestBody LedgerRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey
    ) {
        return ResponseEntity.ok(
                ledgerService.withdrawal(
                        authentication.getName(),
                        request,
                        idempotencyKey
                )
        );
    }

    @GetMapping("/statement")
    public ResponseEntity<List<StatementEntryResponse>> statement(
            Authentication authentication,
            @RequestParam String accountNumber
    ) {
        return ResponseEntity.ok(
                ledgerService.getStatement(
                        authentication.getName(),
                        accountNumber
                )
        );
    }
}