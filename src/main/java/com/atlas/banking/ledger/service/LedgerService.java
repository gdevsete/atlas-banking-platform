package com.atlas.banking.ledger.service;

import com.atlas.banking.audit.AuditService;
import com.atlas.banking.ledger.dto.LedgerRequest;
import com.atlas.banking.ledger.dto.LedgerResponse;
import com.atlas.banking.ledger.dto.StatementEntryResponse;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class LedgerService {

    private final JdbcTemplate jdbcTemplate;
    private final AuditService auditService;

    public LedgerService(JdbcTemplate jdbcTemplate, AuditService auditService) {
        this.jdbcTemplate = jdbcTemplate;
        this.auditService = auditService;
    }

    @Transactional
    public LedgerResponse deposit(
            String email,
            LedgerRequest request,
            String idempotencyKey
    ) {
        return execute(email, request, idempotencyKey, "DEPOSIT");
    }

    @Transactional
    public LedgerResponse withdrawal(
            String email,
            LedgerRequest request,
            String idempotencyKey
    ) {
        return execute(email, request, idempotencyKey, "WITHDRAWAL");
    }

    private LedgerResponse execute(
            String email,
            LedgerRequest request,
            String idempotencyKey,
            String transactionType
    ) {

        validateIdempotencyKey(idempotencyKey);
        lockIdempotencyKey(idempotencyKey);

        UUID accountId = findAndLockAccount(email, request.accountNumber());

        LedgerResponse previous = findPreviousTransaction(
                idempotencyKey,
                accountId,
                transactionType,
                request.amount(),
                request.description()
        );

        if (previous != null) {
            return previous;
        }

        BigDecimal currentBalance = getBalance(accountId);

        if ("WITHDRAWAL".equals(transactionType)
                && currentBalance.compareTo(request.amount()) < 0) {
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "Insufficient balance for this withdrawal."
            );
        }

        UUID transactionId = jdbcTemplate.queryForObject(
                """
                INSERT INTO financial_transactions (
                    transaction_type,
                    status,
                    amount,
                    description,
                    idempotency_key
                )
                VALUES (?, 'PENDING', ?, ?, ?)
                RETURNING id
                """,
                UUID.class,
                transactionType,
                request.amount(),
                request.description(),
                idempotencyKey
        );

        String entryType = "DEPOSIT".equals(transactionType)
                ? "CREDIT"
                : "DEBIT";

        jdbcTemplate.update(
                """
                INSERT INTO ledger_entries (
                    transaction_id,
                    account_id,
                    entry_type,
                    amount
                )
                VALUES (?, ?, ?, ?)
                """,
                transactionId,
                accountId,
                entryType,
                request.amount()
        );

        jdbcTemplate.update(
                """
                UPDATE financial_transactions
                SET status = 'COMPLETED',
                    completed_at = CURRENT_TIMESTAMP
                WHERE id = ?
                """,
                transactionId
        );

        BigDecimal updatedBalance = getBalance(accountId);
        auditService.record(email, transactionType, "FINANCIAL_TRANSACTION", transactionId,
                java.util.Map.of("amount", request.amount().toPlainString(),
                        "accountId", accountId.toString()));

        return findTransactionResponse(transactionId, updatedBalance);
    }

    @Transactional(readOnly = true)
    public List<StatementEntryResponse> getStatement(
            String email,
            String accountNumber
    ) {

        UUID accountId = findAccount(email, accountNumber);

        return jdbcTemplate.query(
                """
                SELECT
                    ft.id AS transaction_id,
                    ft.transaction_type,
                    le.entry_type,
                    ft.status,
                    le.amount,
                    ft.description,
                    le.created_at
                FROM ledger_entries le
                INNER JOIN financial_transactions ft
                    ON ft.id = le.transaction_id
                WHERE le.account_id = ?
                ORDER BY le.created_at DESC
                """,
                (rs, rowNum) -> new StatementEntryResponse(
                        rs.getObject("transaction_id", UUID.class),
                        rs.getString("transaction_type"),
                        rs.getString("entry_type"),
                        rs.getString("status"),
                        rs.getBigDecimal("amount"),
                        rs.getString("description"),
                        rs.getObject("created_at", OffsetDateTime.class)
                ),
                accountId
        );
    }

    private UUID findAndLockAccount(String email, String accountNumber) {

        List<UUID> accounts = jdbcTemplate.query(
                """
                SELECT a.id
                FROM accounts a
                INNER JOIN users u
                    ON u.customer_id = a.customer_id
                WHERE u.email = ?
                  AND a.account_number = ?
                FOR UPDATE OF a
                """,
                (rs, rowNum) -> rs.getObject("id", UUID.class),
                email,
                accountNumber
        );

        if (accounts.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Account not found for this user."
            );
        }

        UUID accountId = accounts.getFirst();

        String status = jdbcTemplate.queryForObject(
                "SELECT status FROM accounts WHERE id = ?",
                String.class,
                accountId
        );

        if (!"ACTIVE".equals(status)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "The account is not active."
            );
        }

        return accountId;
    }

    private UUID findAccount(String email, String accountNumber) {

        List<UUID> accounts = jdbcTemplate.query(
                """
                SELECT a.id
                FROM accounts a
                INNER JOIN users u
                    ON u.customer_id = a.customer_id
                WHERE u.email = ?
                  AND a.account_number = ?
                """,
                (rs, rowNum) -> rs.getObject("id", UUID.class),
                email,
                accountNumber
        );

        if (accounts.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Account not found for this user."
            );
        }

        return accounts.getFirst();
    }

    private BigDecimal getBalance(UUID accountId) {

        return jdbcTemplate.queryForObject(
                """
                SELECT balance
                FROM account_balances
                WHERE account_id = ?
                """,
                BigDecimal.class,
                accountId
        );
    }

    private LedgerResponse findPreviousTransaction(
            String key,
            UUID accountId,
            String transactionType,
            BigDecimal amount,
            String description
    ) {

        List<LedgerResponse> previous = jdbcTemplate.query(
                """
                SELECT
                    ft.id,
                    ft.transaction_type,
                    ft.status,
                    ft.amount,
                    ft.description,
                    ft.created_at,
                    le.account_id
                FROM financial_transactions ft
                INNER JOIN ledger_entries le
                    ON le.transaction_id = ft.id
                WHERE ft.idempotency_key = ?
                """,
                (rs, rowNum) -> mapPreviousTransaction(rs),
                key
        );

        if (previous.isEmpty()) {
            return null;
        }

        LedgerResponse existing = previous.getFirst();

        UUID existingAccount = jdbcTemplate.queryForObject(
                """
                SELECT account_id
                FROM ledger_entries
                WHERE transaction_id = ?
                """,
                UUID.class,
                existing.transactionId()
        );

        if (!existingAccount.equals(accountId)
                || !existing.transactionType().equals(transactionType)
                || existing.amount().compareTo(amount) != 0
                || !java.util.Objects.equals(existing.description(), description)) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This idempotency key has already been used for another operation."
            );
        }

        return findTransactionResponse(
                existing.transactionId(),
                getBalance(accountId)
        );
    }

    private LedgerResponse mapPreviousTransaction(ResultSet rs)
            throws SQLException {

        return new LedgerResponse(
                rs.getObject("id", UUID.class),
                rs.getString("transaction_type"),
                rs.getString("status"),
                rs.getBigDecimal("amount"),
                BigDecimal.ZERO,
                rs.getString("description"),
                rs.getObject("created_at", OffsetDateTime.class)
        );
    }

    private LedgerResponse findTransactionResponse(
            UUID transactionId,
            BigDecimal balance
    ) {

        return jdbcTemplate.queryForObject(
                """
                SELECT
                    id,
                    transaction_type,
                    status,
                    amount,
                    description,
                    created_at
                FROM financial_transactions
                WHERE id = ?
                """,
                (rs, rowNum) -> new LedgerResponse(
                        rs.getObject("id", UUID.class),
                        rs.getString("transaction_type"),
                        rs.getString("status"),
                        rs.getBigDecimal("amount"),
                        balance,
                        rs.getString("description"),
                        rs.getObject("created_at", OffsetDateTime.class)
                ),
                transactionId
        );
    }

    private void validateIdempotencyKey(String key) {

        if (key == null || key.isBlank() || key.length() > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Provide a valid idempotency key of up to 100 characters."
            );
        }
    }

    private void lockIdempotencyKey(String key) {
        jdbcTemplate.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> {}, key);
    }
}
