# Architecture and Code Guide

This guide follows a request through the application: HTTP input, business rules, persistence, and the response.

## System overview

```text
Browser (React + TypeScript)
    │ JSON + Authorization: Bearer <JWT>
    ▼
Spring MVC controllers → application services
    │                         │
    │                    Spring Security / JWT
    ▼
Spring Data JPA + JdbcTemplate
    ▼
PostgreSQL (customers, accounts, transactions, and ledger entries)
```

The frontend is an API client. It does not calculate balances or display success until the API accepts an operation. The `account_balances` view derives balances from credits and debits belonging to completed transactions.

## Backend structure: `src/main/java/com/atlas/banking`

- `AtlasBankingPlatformApplication.java`: Spring Boot entry point.
- `auth/`: user entity, authentication DTOs, repository, controller, and `AuthService`. The service normalises email addresses, delegates password verification to `AuthenticationManager`, and requests a JWT.
- `security/`: `SecurityConfig` defines public and protected routes, stateless sessions, role conversion, and password authentication. `JwtService` creates tokens with a subject, issue time, expiry, and authority.
- `audit/AuditService.java`: writes financial and Pix events to `audit_logs`, linked to the user and affected entity. Audit writes participate in the operation's transaction, so a failed audit rolls back the related operation.
- `config/`: `PasswordConfig` supplies BCrypt with cost 12. `JwtConfig` configures HS256 signing and verification from a Base64 secret. `CorsConfig` reads allowed origins from the environment.
- `customer/`: registration and authenticated profile lookup. `CustomerService` creates the customer, BCrypt-hashed user, and account in a single transaction; it validates CPF check digits.
- `account/`: reads accounts and view-derived balances for the authenticated customer. The JWT determines ownership; the browser cannot choose another customer.
- `ledger/`: simulated deposits, withdrawals, and statements. `LedgerService` locks the account, prevents overdrafts, and writes the transaction and ledger entry atomically.
- `pix/`: internal keys, transfers, payment requests, and QR code generation. `PixService` checks ownership, amount, account state, expiration, and balance; transfer locks use deterministic ordering.
- `common/enums/`: allowed account, customer, transaction, and user-role values.

## HTTP contracts and validation

Classes under `*/dto` define incoming and outgoing JSON. Jakarta Validation annotations reject blank fields, malformed email addresses, invalid amounts, and oversized descriptions before the request reaches business logic. DTOs prevent JPA entities from being exposed directly.

## Frontend structure: `frontend/src`

- `main.tsx`: mounts React and imports the application styles.
- `App.tsx`: application layout, navigation, authentication, overview, Pix, statement, and profile screens. Cards, investments, and loans are not shown because their API workflows are not implemented.
- `api.ts`: centralises the API base URL, JWT header, JSON requests, HTTP errors, `204 No Content` responses, and PNG downloads. Database credentials never enter the browser.
- `styles.css`: responsive layout, loading states, and visual components.
- `vite-env.d.ts`: Vite environment-variable types.

## Registration and authentication flow

1. `POST /api/v1/customers` validates the registration request and CPF.
2. `CustomerService.register` starts a transaction and persists the customer, user, and initial account. The flush before audit lookup makes the newly persisted user visible within that transaction. `PasswordEncoder` stores only a BCrypt hash.
3. `POST /api/v1/auth/login` delegates to `AuthenticationManager`, which uses `DaoAuthenticationProvider` and `BankingUserDetailsService`.
4. After password verification, `JwtService` signs an access token. The browser sends `Authorization: Bearer <token>` on subsequent requests.
5. The API derives the customer identity from the token and scopes resource access to that customer.

There is no public password-reset endpoint. Account recovery requires a separate administrative flow that is outside this application's scope.

## Ledger, balances, and idempotency

The ledger records immutable credit and debit entries linked to a transaction. A deposit creates a completed `DEPOSIT` transaction and a credit; a withdrawal creates a completed `WITHDRAWAL` transaction and a debit. The `account_balances` view includes only completed transactions, so there is no separately updated balance column that can drift from the ledger.

`Idempotency-Key` identifies an operation request. Retrying the same key with the same request returns the existing result instead of duplicating the movement. Reusing a key for a different operation returns a conflict. After the ledger write, the service records an `audit_logs` event without passwords or tokens.

## Pix and payment requests

Pix keys are internal identifiers associated with Atlas accounts. A transfer or payment creates a `PIX` transaction, two ledger entries (source debit and destination credit), and a `pix_transfers` record. The database transaction makes these writes atomic: if any part fails, the full operation rolls back.

A payment request creates an `ATLASPIX:<uuid>` payload and a PNG QR code containing that text. Payment checks the request's expiration and status, resolves the recipient account, and uses the internal transfer workflow. This payload is **not** EMV/BR Code and cannot be read by a real bank or wallet.

## Database and migrations

Versioned migrations live under `src/main/resources/db/migration`:

- `V1__create_initial_schema.sql`: initial customer, user, account, transaction, ledger, Pix, and planned-module tables; also creates `account_balances`.
- `V2__fix_account_currency_and_balance_view.sql`: adjusts the currency type and recreates the balance view.
- `V3__create_pix_charges.sql`: adds payment requests and indexes.

Flyway records applied migrations in `flyway_schema_history`. Do not edit a migration that has already been applied to a shared database; add a new, incremental migration instead. Hibernate uses `ddl-auto: validate` so it does not create or alter the schema. The existing migration files are retained unchanged to preserve Flyway checksums.

## Suggested reading order

1. Read `AuthController` → `AuthService` → `SecurityConfig` → `JwtService`.
2. Follow `CustomerController` → `CustomerService` and inspect `@Transactional` boundaries.
3. Follow `AccountController` → `AccountService` → `AccountRepository`.
4. Compare `LedgerController` and `LedgerService` with the SQL balance view.
5. Follow `PixController` → `PixService`; inspect validation, `FOR UPDATE` locks, idempotency, and paired ledger writes.
6. Read the end-to-end test to see the main flows exercised through HTTP.

## Deliberate limitations

This is an educational banking simulation, not production financial software. It has no external payment-rail integration, real-money movement, card or loan processing, investment workflows, password recovery, or automated frontend browser suite.
