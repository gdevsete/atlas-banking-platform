package com.atlas.banking;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises the HTTP API against the configured local PostgreSQL database. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class BankingApiEndToEndTest {
    private static final String API = "/api/v1";
    private static final String PASSWORD = "LocalDemoPass!2026";

    @Autowired TestRestTemplate http;
    @Autowired JdbcTemplate jdbc;

    @Test
    void completesIsolatedCustomerLedgerPixAndChargeFlows() {
        String runId = UUID.randomUUID().toString();
        String emailA = "atlas-e2e-a-" + runId + "@example.test";
        String emailB = "atlas-e2e-b-" + runId + "@example.test";
        String keyPrefix = "e2e-" + runId + "-";
        try {
            assertEquals(HttpStatus.UNAUTHORIZED, get(API + "/accounts/me", null).getStatusCode());

            Map<String, Object> a = register(emailA, cpf());
            Map<String, Object> b = register(emailB, cpf());
            String accountA = String.valueOf(a.get("accountNumber"));
            String accountB = String.valueOf(b.get("accountNumber"));
            String tokenA = login(emailA);
            String tokenB = login(emailB);

            assertEquals(HttpStatus.OK, get(API + "/customers/me", tokenA).getStatusCode());
            ResponseEntity<java.util.List> accountResponse = http.exchange(API + "/accounts/me", HttpMethod.GET, entity(null, tokenA, null), java.util.List.class);
            assertEquals(HttpStatus.OK, accountResponse.getStatusCode());
            java.util.List<?> accountsA = accountResponse.getBody();
            assertNotNull(accountsA);
            assertEquals(1, accountsA.size());

            Map<String, Object> depositBody = Map.of("accountNumber", accountA, "amount", 100.00, "description", "E2E deposit");
            ResponseEntity<Map> deposit = post(API + "/ledger/deposits", depositBody, tokenA, keyPrefix + "deposit");
            assertEquals(HttpStatus.CREATED, deposit.getStatusCode());
            ResponseEntity<Map> depositRetry = post(API + "/ledger/deposits", depositBody, tokenA, keyPrefix + "deposit");
            assertEquals(deposit.getBody().get("transactionId"), depositRetry.getBody().get("transactionId"));
            assertEquals(HttpStatus.CONFLICT,
                    post(API + "/ledger/deposits", Map.of("accountNumber", accountA, "amount", 100.00, "description", "Outro pedido"), tokenA, keyPrefix + "deposit").getStatusCode());
            ExecutorService callers = Executors.newFixedThreadPool(2);
            try {
                Map<String, Object> concurrentBody = Map.of("accountNumber", accountA, "amount", 5.00, "description", "E2E concurrent idempotency");
                CompletableFuture<ResponseEntity<Map>> first = CompletableFuture.supplyAsync(
                        () -> post(API + "/ledger/deposits", concurrentBody, tokenA, keyPrefix + "concurrent"), callers);
                CompletableFuture<ResponseEntity<Map>> second = CompletableFuture.supplyAsync(
                        () -> post(API + "/ledger/deposits", concurrentBody, tokenA, keyPrefix + "concurrent"), callers);
                ResponseEntity<Map> firstResult = first.join();
                ResponseEntity<Map> secondResult = second.join();
                assertEquals(HttpStatus.CREATED, firstResult.getStatusCode());
                assertEquals(HttpStatus.CREATED, secondResult.getStatusCode());
                assertEquals(firstResult.getBody().get("transactionId"), secondResult.getBody().get("transactionId"));
            } finally {
                callers.shutdownNow();
            }

            Map<String, Object> withdrawalBody = Map.of("accountNumber", accountA, "amount", 15.00);
            post(API + "/ledger/withdrawals", withdrawalBody, tokenA, keyPrefix + "withdrawal");
            post(API + "/ledger/withdrawals", withdrawalBody, tokenA, keyPrefix + "withdrawal");
            assertEquals(HttpStatus.UNPROCESSABLE_CONTENT,
                    post(API + "/ledger/withdrawals", Map.of("accountNumber", accountA, "amount", 1000), tokenA, keyPrefix + "overspend").getStatusCode());
            assertEquals(HttpStatus.BAD_REQUEST,
                    post(API + "/ledger/deposits", Map.of("accountNumber", accountA), tokenA, keyPrefix + "invalid").getStatusCode());

            ResponseEntity<Map> key = post(API + "/pix/keys", Map.of("keyType", "RANDOM", "accountNumber", accountB), tokenB, null);
            assertEquals(HttpStatus.CREATED, key.getStatusCode());
            String pixKey = String.valueOf(key.getBody().get("keyValue"));
            Map<String, Object> transferBody = Map.of("pixKey", pixKey, "amount", 25.00, "sourceAccountNumber", accountA, "description", "E2E Pix");
            ResponseEntity<Map> transfer = post(API + "/pix/transfers", transferBody, tokenA, keyPrefix + "transfer");
            ResponseEntity<Map> transferRetry = post(API + "/pix/transfers", transferBody, tokenA, keyPrefix + "transfer");
            assertEquals(HttpStatus.OK, transfer.getStatusCode());
            assertEquals(transfer.getBody().get("transferId"), transferRetry.getBody().get("transferId"));
            assertEquals(HttpStatus.CONFLICT,
                    post(API + "/pix/transfers", Map.of("pixKey", pixKey, "amount", 26, "sourceAccountNumber", accountA), tokenA, keyPrefix + "transfer").getStatusCode());
            assertEquals(HttpStatus.CONFLICT,
                    post(API + "/pix/transfers", Map.of("pixKey", pixKey, "amount", 25, "sourceAccountNumber", accountA, "description", "Outro pedido"), tokenA, keyPrefix + "transfer").getStatusCode());

            assertEquals(HttpStatus.NOT_FOUND,
                    get(API + "/ledger/statement?accountNumber=" + accountB, tokenA).getStatusCode());

            ResponseEntity<Map> charge = post(API + "/pix/charges", Map.of("amount", 10.00, "description", "E2E payment request", "expirationMinutes", 30, "accountNumber", accountB), tokenB, null);
            assertEquals(HttpStatus.CREATED, charge.getStatusCode());
            String chargeId = String.valueOf(charge.getBody().get("id"));
            String payload = String.valueOf(charge.getBody().get("payload"));
            ResponseEntity<byte[]> qr = http.exchange(API + "/pix/charges/" + chargeId + "/qrcode", HttpMethod.GET,
                    entity(null, tokenB, null), byte[].class);
            assertEquals(HttpStatus.OK, qr.getStatusCode());
            assertEquals(MediaType.IMAGE_PNG, qr.getHeaders().getContentType());
            assertTrue(qr.getBody() != null && qr.getBody().length > 100);
            assertEquals(HttpStatus.NOT_FOUND,
                    get(API + "/pix/charges/" + chargeId, tokenA).getStatusCode());
            ResponseEntity<Map> paid = post(API + "/pix/payments?sourceAccountNumber=" + accountA,
                    Map.of("payload", payload), tokenA, keyPrefix + "charge-payment");
            assertEquals(HttpStatus.OK, paid.getStatusCode());
            ResponseEntity<Map> paidRetry = post(API + "/pix/payments?sourceAccountNumber=" + accountA,
                    Map.of("payload", payload), tokenA, keyPrefix + "charge-payment");
            assertEquals(paid.getBody().get("transferId"), paidRetry.getBody().get("transferId"));
            assertEquals("PAID", get(API + "/pix/charges/" + chargeId, tokenB).getBody().get("status"));
            ResponseEntity<Map> otherCharge = post(API + "/pix/charges", Map.of("amount", 10.00, "description", "Another payment request", "expirationMinutes", 30, "accountNumber", accountB), tokenB, null);
            assertEquals(HttpStatus.CONFLICT,
                    post(API + "/pix/payments?sourceAccountNumber=" + accountA,
                            Map.of("payload", otherCharge.getBody().get("payload")), tokenA, keyPrefix + "charge-payment").getStatusCode());

            ResponseEntity<Map> expiring = post(API + "/pix/charges", Map.of("amount", 1.00, "expirationMinutes", 5, "accountNumber", accountB), tokenB, null);
            String expiringId = String.valueOf(expiring.getBody().get("id"));
            jdbc.update("UPDATE pix_charges SET expires_at = CURRENT_TIMESTAMP - INTERVAL '1 minute' WHERE id = ?", UUID.fromString(expiringId));
            assertEquals(HttpStatus.CONFLICT,
                    post(API + "/pix/payments?sourceAccountNumber=" + accountA,
                            Map.of("payload", expiring.getBody().get("payload")), tokenA, keyPrefix + "expired").getStatusCode());
            assertEquals("EXPIRED", get(API + "/pix/charges/" + expiringId, tokenB).getBody().get("status"));

            ResponseEntity<java.util.List> statement = http.exchange(API + "/ledger/statement?accountNumber=" + accountA, HttpMethod.GET, entity(null, tokenA, null), java.util.List.class);
            assertNotNull(statement.getBody());
            assertFalse(statement.getBody().isEmpty());
            ResponseEntity<java.util.List> transfers = http.exchange(API + "/pix/transfers", HttpMethod.GET, entity(null, tokenA, null), java.util.List.class);
            assertEquals(HttpStatus.OK, transfers.getStatusCode());
            assertFalse(transfers.getBody().isEmpty());
        } finally {
            cleanup(emailA, emailB, keyPrefix);
        }
    }

    private Map<String, Object> register(String email, String cpf) {
        Map<String, Object> body = new HashMap<>();
        body.put("fullName", "E2E demo customer");
        body.put("cpf", cpf);
        body.put("email", email);
        body.put("birthDate", LocalDate.of(1990, 1, 1).toString());
        body.put("password", PASSWORD);
        ResponseEntity<Map> response = post(API + "/customers", body, null, null);
        assertEquals(HttpStatus.CREATED, response.getStatusCode(), String.valueOf(response.getBody()));
        return response.getBody();
    }

    private String login(String email) {
        ResponseEntity<Map> response = post(API + "/auth/login", Map.of("email", email, "password", PASSWORD), null, null);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        return String.valueOf(response.getBody().get("accessToken"));
    }

    private ResponseEntity<Map> get(String path, String token) {
        return http.exchange(path, HttpMethod.GET, entity(null, token, null), Map.class);
    }

    private ResponseEntity<Map> post(String path, Object body, String token, String idempotencyKey) {
        return http.exchange(path, HttpMethod.POST, entity(body, token, idempotencyKey), Map.class);
    }

    private HttpEntity<Object> entity(Object body, String token, String idempotencyKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) headers.setBearerAuth(token);
        if (idempotencyKey != null) headers.set("Idempotency-Key", idempotencyKey);
        return new HttpEntity<>(body, headers);
    }

    private String cpf() {
        SecureRandom random = new SecureRandom();
        int[] digits = new int[11];
        do {
            for (int i = 0; i < 9; i++) digits[i] = random.nextInt(10);
        } while (java.util.Arrays.stream(digits, 0, 9).distinct().count() == 1);
        digits[9] = checkDigit(digits, 9);
        digits[10] = checkDigit(digits, 10);
        StringBuilder value = new StringBuilder();
        for (int digit : digits) value.append(digit);
        return value.toString();
    }

    private int checkDigit(int[] digits, int length) {
        int sum = 0;
        for (int i = 0; i < length; i++) sum += digits[i] * (length + 1 - i);
        int result = 11 - sum % 11;
        return result >= 10 ? 0 : result;
    }

    private void cleanup(String emailA, String emailB, String keyPrefix) {
        jdbc.update("DELETE FROM pix_charges WHERE account_id IN (SELECT a.id FROM accounts a JOIN customers c ON c.id = a.customer_id WHERE c.email IN (?, ?))", emailA, emailB);
        jdbc.update("DELETE FROM pix_transfers WHERE source_account_id IN (SELECT a.id FROM accounts a JOIN customers c ON c.id = a.customer_id WHERE c.email IN (?, ?)) OR destination_account_id IN (SELECT a.id FROM accounts a JOIN customers c ON c.id = a.customer_id WHERE c.email IN (?, ?))", emailA, emailB, emailA, emailB);
        jdbc.update("DELETE FROM pix_keys WHERE account_id IN (SELECT a.id FROM accounts a JOIN customers c ON c.id = a.customer_id WHERE c.email IN (?, ?))", emailA, emailB);
        jdbc.update("DELETE FROM ledger_entries WHERE account_id IN (SELECT a.id FROM accounts a JOIN customers c ON c.id = a.customer_id WHERE c.email IN (?, ?))", emailA, emailB);
        jdbc.update("DELETE FROM financial_transactions WHERE idempotency_key LIKE ?", keyPrefix + "%");
        jdbc.update("DELETE FROM audit_logs WHERE user_id IN (SELECT id FROM users WHERE email IN (?, ?))", emailA, emailB);
        jdbc.update("DELETE FROM users WHERE email IN (?, ?)", emailA, emailB);
        jdbc.update("DELETE FROM accounts WHERE customer_id IN (SELECT id FROM customers WHERE email IN (?, ?))", emailA, emailB);
        jdbc.update("DELETE FROM customers WHERE email IN (?, ?)", emailA, emailB);
    }
}
