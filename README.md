# Atlas Banking

**A full-stack banking simulation built to demonstrate backend engineering with Java, Spring Boot, PostgreSQL, and React.**

This portfolio project focuses on the engineering behind financial workflows: secure authentication, transactional ledger entries, concurrency-safe idempotency, database migrations, and an API-driven user interface. It is designed as a practical code sample for Java and backend software engineering opportunities in Ireland.

> Atlas Banking is an educational simulation. It does not connect to banks or the Brazilian Pix network, and it does not handle real money. Its `ATLASPIX` QR payload is application-specific, not an official BR Code.

## What the project demonstrates

- **Layered Spring Boot API:** controllers, validated request/response DTOs, services, Spring Data JPA, and targeted PostgreSQL queries with `JdbcTemplate`.
- **Authentication and access control:** BCrypt password hashing, Spring Security, stateless JWT authentication, role-based authorization, and ownership checks.
- **Transactional financial workflows:** deposits, withdrawals, and internal transfers write ledger entries atomically; balances are derived from completed transactions rather than stored as mutable account totals.
- **Concurrency and idempotency:** PostgreSQL-backed serialization ensures retries do not duplicate a financial operation, while reusing a key for a different request returns a conflict.
- **Database discipline:** Flyway migrations, Hibernate schema validation, PostgreSQL constraints, deterministic row locking, and audit records.
- **Full-stack delivery:** a responsive React and TypeScript client for account overview, ledger history, internal Pix transfers, and payment requests.
- **Verification:** unit tests and an HTTP end-to-end test against PostgreSQL cover authentication, account access, ledger behavior, Pix, QR codes, validation, expiration, and concurrent retries.

## Features

- Customer registration with CPF validation and BCrypt-protected passwords.
- Login that issues short-lived JWT access tokens.
- Account profile, account list, and ledger-derived balances.
- Simulated deposits and withdrawals with idempotency keys.
- Internal Pix keys, transfers, payment requests, and PNG QR code generation.
- Ownership, account status, balance, amount, expiration, and request validation.
- Audit logging for financial operations.

Cards, investments, loans, profile editing, and password recovery are not implemented as working API features and are intentionally not presented as available product flows.

## Technology

| Area | Technology |
|---|---|
| Backend | Java 25, Spring Boot 4.2, Spring MVC, Spring Security |
| Persistence | PostgreSQL 18, Spring Data JPA, `JdbcTemplate`, Flyway |
| Authentication | BCrypt, JWT, OAuth 2.0 Resource Server support |
| QR codes | ZXing |
| Frontend | React, TypeScript, Vite |
| Tests | JUnit, Spring Boot Test, HTTP end-to-end tests |

## Architecture

```text
React + TypeScript
        │ JSON / Bearer JWT
        ▼
Spring MVC controllers ── Spring Security
        │
        ▼
Application services (validation, authorization, transactions)
        │                         │
        ├── Spring Data JPA       └── JdbcTemplate
        ▼
PostgreSQL ── Flyway migrations ── audit log
```

The `account_balances` view calculates each balance from completed ledger entries. A transfer records a debit and a credit in one database transaction. Account rows are locked in deterministic order to reduce deadlocks. Idempotency keys are checked and serialized in PostgreSQL so concurrent retries cannot create duplicate operations.

## Run locally on Windows

### Prerequisites

- Windows 10/11 with Windows PowerShell 5.1 or PowerShell 7.
- JDK 25.
- PostgreSQL 18 and a database named `atlas_banking`.
- Node.js 20.19+ or 22.12+, with npm.

The application connects to the local PostgreSQL server as `postgres` by default. Set `DB_URL` or `DB_USERNAME` in the current PowerShell process first if your local setup differs. The backend prompts securely for `DB_PASSWORD` and generates an ephemeral JWT signing key when `JWT_SECRET` is not supplied.

If script execution is restricted by Windows PowerShell, use `-ExecutionPolicy Bypass` for the individual process as shown below. This does not change the machine-wide execution policy.

1. In a PowerShell window, move to the project root and start the API:

   ```powershell
   Set-Location C:\path\to\atlas-banking-platform
   powershell -ExecutionPolicy Bypass -File .\start-backend.ps1
   ```

   Keep the window open. The API runs at `http://localhost:8080`. On a new database, Flyway applies V1–V3; on an already migrated database, Flyway validates its history.

2. In a second PowerShell window, start the web client:

   ```powershell
   Set-Location C:\path\to\atlas-banking-platform
   powershell -ExecutionPolicy Bypass -File .\start-frontend.ps1
   ```

3. Open [`http://localhost:5173`](http://localhost:5173), create an account, and explore the simulated workflows. Use a new email address for registration.

## Configuration

| Variable | Default or purpose |
|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/atlas_banking` |
| `DB_USERNAME` | `postgres` |
| `DB_PASSWORD` | Required; entered securely by the backend and verification scripts |
| `JWT_SECRET` | Base64-encoded key of at least 32 bytes; generated ephemerally for local runs if absent |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173`; accepts comma-separated origins |
| `VITE_API_URL` | `http://localhost:8080/api/v1`; override in `frontend/.env.local` if needed |

Do not commit credentials or local `.env` files. `.gitignore` excludes environment files, build output, dependency folders, logs, and IDE workspace state. Access tokens expire after 15 minutes by default; the demo client stores its token in `localStorage` for learning purposes.

## Verification

With the local PostgreSQL database available, run the backend suite:

```powershell
powershell -ExecutionPolicy Bypass -File .\verify-backend.ps1
```

The script requests the database password and runs `mvnw.cmd clean verify`. The end-to-end test creates temporary customers through HTTP and removes its test records when finished. Coverage includes registration and login, JWT access, account ownership, deposits and withdrawals, insufficient funds, idempotency (including concurrent retries), internal transfers, payment requests, QR code generation, expiration, and the ledger statement.

Build the frontend separately:

```powershell
Set-Location .\frontend
npm ci
npm run build
```

The frontend build checks TypeScript and produces `frontend/dist`. There is no automated component or browser test suite yet.

## API and technical notes

- API contract and implemented scope: [docs/API_SCOPE.md](docs/API_SCOPE.md)
- Architecture and study guide: [docs/ARCHITECTURE_GUIDE.md](docs/ARCHITECTURE_GUIDE.md)
- Pix endpoint examples: [README-PIX.md](README-PIX.md)
- Database version history: `src/main/resources/db/migration`

Flyway migrations V1–V3 are preserved and must not be edited after they have been applied. Hibernate uses `ddl-auto: validate`; it does not create or modify the schema. Add future schema changes as new, incremental migrations.

## Scope and production readiness

This project is intentionally a local educational simulation, not production banking software. Pix transfers are internal to Atlas accounts; deposits and withdrawals do not move real funds. There is no external payment-rail integration, production deployment configuration, account recovery flow, or automated browser test suite.
