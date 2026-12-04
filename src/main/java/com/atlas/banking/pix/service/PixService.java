package com.atlas.banking.pix.service;

import com.atlas.banking.audit.AuditService;
import com.atlas.banking.pix.dto.*;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.*;

@Service
public class PixService {

    private final JdbcTemplate jdbc;
    private final AuditService auditService;

    public PixService(JdbcTemplate jdbc, AuditService auditService) {
        this.jdbc = jdbc;
        this.auditService = auditService;
    }

    @Transactional
    public PixKeyResponse createKey(String email, PixKeyRequest request) {
        UUID accountId = findOwnedAccount(email, request.accountNumber(), true);
        String type = request.keyType().trim().toUpperCase(Locale.ROOT);

        if (!Set.of("CPF", "EMAIL", "PHONE", "RANDOM").contains(type)) {
            throw badRequest("Invalid key type. Use CPF, EMAIL, PHONE, or RANDOM.");
        }

        String value = type.equals("RANDOM")
                ? UUID.randomUUID().toString()
                : normalizeKey(type, request.keyValue());

        Integer exists = jdbc.queryForObject(
                "SELECT COUNT(*) FROM pix_keys WHERE key_value = ?",
                Integer.class, value
        );
        if (exists != null && exists > 0) {
            throw conflict("This Pix key is already registered.");
        }

        UUID id = jdbc.queryForObject("""
                INSERT INTO pix_keys (account_id, key_type, key_value, status)
                VALUES (?, ?, ?, 'ACTIVE')
                RETURNING id
                """, UUID.class, accountId, type, value);

        PixKeyResponse response = findKeyById(id);
        auditService.record(email, "PIX_KEY_CREATED", "PIX_KEY", id,
                Map.of("keyType", type));
        return response;
    }

    @Transactional(readOnly = true)
    public List<PixKeyResponse> listKeys(String email) {
        return jdbc.query("""
                SELECT pk.id, pk.key_type, pk.key_value, pk.status,
                       a.account_number, pk.created_at
                FROM pix_keys pk
                JOIN accounts a ON a.id = pk.account_id
                JOIN users u ON u.customer_id = a.customer_id
                WHERE u.email = ?
                ORDER BY pk.created_at DESC
                """, this::mapKey, email);
    }

    @Transactional
    public void deactivateKey(String email, UUID keyId) {
        int changed = jdbc.update("""
                UPDATE pix_keys pk
                SET status = 'INACTIVE'
                FROM accounts a
                JOIN users u ON u.customer_id = a.customer_id
                WHERE pk.account_id = a.id
                  AND u.email = ?
                  AND pk.id = ?
                  AND pk.status = 'ACTIVE'
                """, email, keyId);

        if (changed == 0) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "No active key was found for this user."
            );
        }
        auditService.record(email, "PIX_KEY_DEACTIVATED", "PIX_KEY", keyId, Map.of());
    }

    @Transactional
    public PixChargeResponse createCharge(String email, PixChargeRequest request) {
        BigDecimal amount = normalizeAmount(request.amount());
        int minutes = request.expirationMinutes() == null ? 30 : request.expirationMinutes();

        if (minutes < 5 || minutes > 1440) {
            throw badRequest("The payment request expiry must be between 5 and 1,440 minutes.");
        }

        UUID accountId = findOwnedAccount(email, request.accountNumber(), true);
        UUID chargeId = UUID.randomUUID();
        String payload = "ATLASPIX:" + chargeId;

        PixChargeResponse response = jdbc.queryForObject("""
                INSERT INTO pix_charges (
                    id, account_id, amount, description, payload,
                    status, expires_at
                )
                VALUES (?, ?, ?, ?, ?, 'PENDING',
                        CURRENT_TIMESTAMP + (? * INTERVAL '1 minute'))
                RETURNING id, amount, description, payload, status,
                          expires_at, created_at
                """, (rs, rowNum) -> mapCharge(rs),
                chargeId, accountId, amount, request.description(), payload, minutes);
        auditService.record(email, "PIX_CHARGE_CREATED", "PIX_CHARGE", chargeId,
                Map.of("amount", amount.toPlainString(), "accountId", accountId.toString()));
        return response;
    }

    @Transactional(readOnly = true)
    public PixChargeResponse getCharge(String email, UUID chargeId) {
        List<PixChargeResponse> result = jdbc.query("""
                SELECT pc.id, pc.amount, pc.description, pc.payload, pc.status,
                       pc.expires_at, pc.created_at
                FROM pix_charges pc
                JOIN accounts a ON a.id = pc.account_id
                JOIN users u ON u.customer_id = a.customer_id
                WHERE u.email = ? AND pc.id = ?
                """, (rs, rowNum) -> mapCharge(rs), email, chargeId);

        if (result.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment request not found.");
        }
        return result.getFirst();
    }

    public byte[] generateChargeQrCode(String email, UUID chargeId) {
        PixChargeResponse charge = getCharge(email, chargeId);
        try {
            Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
            hints.put(EncodeHintType.MARGIN, 2);
            BitMatrix matrix = new MultiFormatWriter().encode(
                    charge.payload(), BarcodeFormat.QR_CODE, 420, 420, hints
            );
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", output);
            return output.toByteArray();
        } catch (WriterException | IOException ex) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR, "Could not generate the QR code."
            );
        }
    }

    @Transactional(noRollbackFor = PixChargeExpiredException.class)
    public PixTransferResponse payCharge(
            String email, String payload, String idempotencyKey, String sourceAccountNumber
    ) {
        validateIdempotencyKey(idempotencyKey);
        lockIdempotencyKey(idempotencyKey);
        List<ChargeRow> charges = jdbc.query("""
                SELECT id, account_id, amount, description, status, expires_at
                FROM pix_charges
                WHERE payload = ?
                FOR UPDATE
                """, (rs, rowNum) -> new ChargeRow(
                rs.getObject("id", UUID.class),
                rs.getObject("account_id", UUID.class),
                rs.getBigDecimal("amount"),
                rs.getString("description"),
                rs.getString("status"),
                rs.getObject("expires_at", OffsetDateTime.class)
        ), payload);

        if (charges.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment request not found.");
        }

        ChargeRow charge = charges.getFirst();
        BigDecimal previousAmount = findAmountForIdempotency(idempotencyKey);
        if (previousAmount != null) {
            UUID sourceId = findOwnedAccount(email, sourceAccountNumber, false);
            return findPreviousTransfer(email, idempotencyKey, previousAmount,
                    sourceAccountNumber, sourceId, charge.accountId(), charge.id(), charge.description());
        }
        if (!"PENDING".equals(charge.status())) {
            throw conflict("This payment request is no longer available for payment.");
        }
        if (charge.expiresAt().isBefore(OffsetDateTime.now())) {
            jdbc.update("UPDATE pix_charges SET status = 'EXPIRED' WHERE id = ?", charge.id());
            throw new PixChargeExpiredException();
        }

        UUID sourceId = findOwnedAccount(email, sourceAccountNumber, false);
        return executeTransfer(
                email, sourceId, charge.accountId(), null, charge.amount(),
                charge.description(), idempotencyKey, charge.id()
        );
    }

    @Transactional
    public PixTransferResponse transferByKey(
            String email, PixTransferRequest request, String idempotencyKey
    ) {
        validateIdempotencyKey(idempotencyKey);
        lockIdempotencyKey(idempotencyKey);
        BigDecimal amount = normalizeAmount(request.amount());
        String key = request.pixKey().trim();
        List<KeyDestination> destinations = jdbc.query("""
                SELECT pk.id AS pix_key_id, pk.account_id, pk.status
                FROM pix_keys pk
                WHERE LOWER(pk.key_value) = LOWER(?)
                """, (rs, rowNum) -> new KeyDestination(
                rs.getObject("pix_key_id", UUID.class),
                rs.getObject("account_id", UUID.class),
                rs.getString("status")
        ), key);

        if (destinations.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Pix key not found.");
        }

        UUID sourceId = findOwnedAccount(email, request.sourceAccountNumber(), false);
        KeyDestination destination = destinations.getFirst();
        BigDecimal previousAmount = findAmountForIdempotency(idempotencyKey);
        if (previousAmount != null) {
            return findPreviousTransfer(email, idempotencyKey, previousAmount,
                    request.sourceAccountNumber(), sourceId, destination.accountId(), null,
                    request.description());
        }
        if (!"ACTIVE".equals(destination.status())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Pix key not found.");
        }

        return executeTransfer(
                email, sourceId, destination.accountId(), destination.pixKeyId(),
                amount, request.description(), idempotencyKey, null
        );
    }

    @Transactional(readOnly = true)
    public List<PixTransferResponse> listTransfers(String email) {
        return jdbc.query("""
                SELECT pt.id AS transfer_id,
                       ft.id AS transaction_id,
                       pt.end_to_end_id,
                       ft.status,
                       ft.amount,
                       pt.description,
                       src.account_number AS source_account,
                       dst.account_number AS destination_account,
                       pt.created_at
                FROM pix_transfers pt
                JOIN financial_transactions ft ON ft.id = pt.transaction_id
                JOIN accounts src ON src.id = pt.source_account_id
                JOIN accounts dst ON dst.id = pt.destination_account_id
                JOIN users u ON u.customer_id = src.customer_id OR u.customer_id = dst.customer_id
                WHERE u.email = ?
                ORDER BY pt.created_at DESC
                """, (rs, rowNum) -> mapTransfer(rs, null), email);
    }

    private PixTransferResponse executeTransfer(
            String email,
            UUID sourceId,
            UUID destinationId,
            UUID pixKeyId,
            BigDecimal amount,
            String description,
            String idempotencyKey,
            UUID chargeId
    ) {
        if (sourceId.equals(destinationId)) {
            throw badRequest("You cannot transfer money to your own account.");
        }

        // Lock both accounts in a deterministic order to reduce deadlocks.
        List<AccountLock> locks = jdbc.query("""
                SELECT id, status
                FROM accounts
                WHERE id IN (?, ?)
                ORDER BY id
                FOR UPDATE
                """, (rs, rowNum) -> new AccountLock(
                rs.getObject("id", UUID.class), rs.getString("status")
        ), sourceId, destinationId);

        if (locks.size() != 2) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "One of the accounts was not found.");
        }
        if (locks.stream().anyMatch(a -> !"ACTIVE".equals(a.status()))) {
            throw conflict("One of the accounts is not active.");
        }

        BigDecimal balance = getBalance(sourceId);
        if (balance.compareTo(amount) < 0) {
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY, "Insufficient balance for this Pix transfer."
            );
        }

        UUID transactionId = jdbc.queryForObject("""
                INSERT INTO financial_transactions (
                    transaction_type, status, amount, description,
                    idempotency_key, reference_id
                )
                VALUES ('PIX', 'PENDING', ?, ?, ?, ?)
                RETURNING id
                """, UUID.class, amount, description, idempotencyKey, chargeId);

        jdbc.update("""
                INSERT INTO ledger_entries (transaction_id, account_id, entry_type, amount)
                VALUES (?, ?, 'DEBIT', ?), (?, ?, 'CREDIT', ?)
                """, transactionId, sourceId, amount,
                transactionId, destinationId, amount);

        jdbc.update("""
                UPDATE financial_transactions
                SET status = 'COMPLETED', completed_at = CURRENT_TIMESTAMP
                WHERE id = ?
                """, transactionId);

        String endToEndId = "ATLAS" + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT);

        UUID transferId = jdbc.queryForObject("""
                INSERT INTO pix_transfers (
                    transaction_id, source_account_id, destination_account_id,
                    pix_key_id, end_to_end_id, description
                )
                VALUES (?, ?, ?, ?, ?, ?)
                RETURNING id
                """, UUID.class, transactionId, sourceId, destinationId,
                pixKeyId, endToEndId, description);

        if (chargeId != null) {
            int updated = jdbc.update("""
                    UPDATE pix_charges
                    SET status = 'PAID', transaction_id = ?, paid_at = CURRENT_TIMESTAMP
                    WHERE id = ? AND status = 'PENDING'
                    """, transactionId, chargeId);
            if (updated != 1) {
                throw conflict("The payment request has already been paid or is unavailable.");
            }
        }

        PixTransferResponse response = findTransferById(transferId, getBalance(sourceId));
        auditService.record(email, chargeId == null ? "PIX_TRANSFER_SENT" : "PIX_CHARGE_PAID",
                "PIX_TRANSFER", transferId,
                Map.of("amount", amount.toPlainString(), "transactionId", transactionId.toString()));
        return response;
    }

    private PixTransferResponse findPreviousTransfer(
            String email, String key, BigDecimal amount, String sourceAccountNumber,
            UUID expectedSourceId, UUID expectedDestinationId, UUID expectedChargeId,
            String expectedDescription
    ) {
        List<PreviousTransfer> previous = jdbc.query("""
                SELECT pt.id AS transfer_id, ft.id AS transaction_id,
                       ft.amount, ft.reference_id, pt.source_account_id,
                       pt.destination_account_id, pt.description
                FROM financial_transactions ft
                JOIN pix_transfers pt ON pt.transaction_id = ft.id
                JOIN accounts a ON a.id = pt.source_account_id
                JOIN users u ON u.customer_id = a.customer_id
                WHERE ft.idempotency_key = ? AND u.email = ?
                """, (rs, rowNum) -> new PreviousTransfer(
                rs.getObject("transfer_id", UUID.class),
                rs.getObject("transaction_id", UUID.class),
                rs.getBigDecimal("amount"),
                rs.getObject("source_account_id", UUID.class),
                rs.getObject("destination_account_id", UUID.class),
                rs.getObject("reference_id", UUID.class),
                rs.getString("description")
        ), key, email);

        if (previous.isEmpty()) {
            throw conflict("This idempotency key has already been used for another operation.");
        }
        PreviousTransfer p = previous.getFirst();
        if (p.amount().compareTo(amount) != 0) {
            throw conflict("This idempotency key has already been used with a different amount.");
        }
        if (!p.sourceAccountId().equals(expectedSourceId)
                || !p.destinationAccountId().equals(expectedDestinationId)
                || !Objects.equals(p.chargeId(), expectedChargeId)
                || !Objects.equals(p.description(), expectedDescription)) {
            throw conflict("This idempotency key has already been used for another operation.");
        }
        if (sourceAccountNumber != null && !sourceAccountNumber.isBlank()) {
            UUID requestedSource = findOwnedAccount(email, sourceAccountNumber, false);
            if (!requestedSource.equals(p.sourceAccountId())) {
                throw conflict("This idempotency key belongs to a different account.");
            }
        }
        return findTransferById(p.transferId(), getBalance(p.sourceAccountId()));
    }

    private BigDecimal findAmountForIdempotency(String key) {
        List<BigDecimal> amounts = jdbc.query(
                "SELECT amount FROM financial_transactions WHERE idempotency_key = ?",
                (rs, rowNum) -> rs.getBigDecimal("amount"), key
        );
        return amounts.isEmpty() ? null : amounts.getFirst();
    }

    private PixTransferResponse findTransferById(UUID transferId, BigDecimal balance) {
        return jdbc.queryForObject("""
                SELECT pt.id AS transfer_id, ft.id AS transaction_id,
                       pt.end_to_end_id, ft.status, ft.amount, pt.description,
                       src.account_number AS source_account,
                       dst.account_number AS destination_account,
                       pt.created_at
                FROM pix_transfers pt
                JOIN financial_transactions ft ON ft.id = pt.transaction_id
                JOIN accounts src ON src.id = pt.source_account_id
                JOIN accounts dst ON dst.id = pt.destination_account_id
                WHERE pt.id = ?
                """, (rs, rowNum) -> mapTransfer(rs, balance), transferId);
    }

    private PixTransferResponse mapTransfer(ResultSet rs, BigDecimal balance) throws SQLException {
        return new PixTransferResponse(
                rs.getObject("transfer_id", UUID.class),
                rs.getObject("transaction_id", UUID.class),
                rs.getString("end_to_end_id"),
                rs.getString("status"),
                rs.getBigDecimal("amount"),
                rs.getString("description"),
                rs.getString("source_account"),
                rs.getString("destination_account"),
                rs.getObject("created_at", OffsetDateTime.class),
                balance
        );
    }

    private UUID findOwnedAccount(String email, String accountNumber, boolean lock) {
        String sql = """
                SELECT a.id
                FROM accounts a
                JOIN users u ON u.customer_id = a.customer_id
                WHERE u.email = ?
                """ + (accountNumber == null || accountNumber.isBlank()
                ? " ORDER BY a.created_at LIMIT 1"
                : " AND a.account_number = ? LIMIT 1")
                + (lock ? " FOR UPDATE OF a" : "");

        List<UUID> ids = accountNumber == null || accountNumber.isBlank()
                ? jdbc.query(sql, (rs, rowNum) -> rs.getObject("id", UUID.class), email)
                : jdbc.query(sql, (rs, rowNum) -> rs.getObject("id", UUID.class), email, accountNumber);

        if (ids.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found for this user.");
        }
        return ids.getFirst();
    }

    private BigDecimal getBalance(UUID accountId) {
        return jdbc.queryForObject(
                "SELECT balance FROM account_balances WHERE account_id = ?",
                BigDecimal.class, accountId
        );
    }

    private PixKeyResponse findKeyById(UUID id) {
        return jdbc.queryForObject("""
                SELECT pk.id, pk.key_type, pk.key_value, pk.status,
                       a.account_number, pk.created_at
                FROM pix_keys pk
                JOIN accounts a ON a.id = pk.account_id
                WHERE pk.id = ?
                """, this::mapKey, id);
    }

    private PixKeyResponse mapKey(ResultSet rs, int rowNum) throws SQLException {
        return new PixKeyResponse(
                rs.getObject("id", UUID.class),
                rs.getString("key_type"),
                rs.getString("key_value"),
                rs.getString("status"),
                rs.getString("account_number"),
                rs.getObject("created_at", OffsetDateTime.class)
        );
    }

    private PixChargeResponse mapCharge(ResultSet rs) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        return new PixChargeResponse(
                id,
                rs.getBigDecimal("amount"),
                rs.getString("description"),
                rs.getString("payload"),
                rs.getString("status"),
                rs.getObject("expires_at", OffsetDateTime.class),
                rs.getObject("created_at", OffsetDateTime.class),
                "/api/v1/pix/charges/" + id + "/qrcode"
        );
    }

    private String normalizeKey(String type, String raw) {
        if (raw == null || raw.isBlank()) {
            throw badRequest("Enter a value for the Pix key.");
        }
        String value = raw.trim();
        return switch (type) {
            case "CPF" -> {
                String digits = value.replaceAll("\\D", "");
                if (!digits.matches("\\d{11}")) throw badRequest("CPF must contain 11 digits.");
                yield digits;
            }
            case "EMAIL" -> {
                String email = value.toLowerCase(Locale.ROOT);
                if (!email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
                    throw badRequest("Invalid email address.");
                }
                yield email;
            }
            case "PHONE" -> {
                String phone = value.replaceAll("[^0-9+]", "");
                if (!phone.matches("^\\+?\\d{10,15}$")) throw badRequest("Invalid phone number.");
                yield phone;
            }
            default -> throw badRequest("Invalid key type.");
        };
    }

    private BigDecimal normalizeAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw badRequest("Amount must be greater than zero.");
        }
        try {
            return amount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ex) {
            throw badRequest("Amount must have no more than two decimal places.");
        }
    }

    private void validateIdempotencyKey(String key) {
        if (key == null || key.isBlank() || key.length() > 100) {
            throw badRequest("Provide an Idempotency-Key header of up to 100 characters.");
        }
    }

    private void lockIdempotencyKey(String key) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> {}, key);
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private static final class PixChargeExpiredException extends ResponseStatusException {
        private PixChargeExpiredException() {
            super(HttpStatus.CONFLICT, "This payment request has expired.");
        }
    }

    private record ChargeRow(UUID id, UUID accountId, BigDecimal amount,
                             String description, String status, OffsetDateTime expiresAt) {}
    private record KeyDestination(UUID pixKeyId, UUID accountId, String status) {}
    private record AccountLock(UUID id, String status) {}
    private record PreviousTransfer(UUID transferId, UUID transactionId,
                                    BigDecimal amount, UUID sourceAccountId,
                                    UUID destinationAccountId, UUID chargeId,
                                    String description) {}
}
