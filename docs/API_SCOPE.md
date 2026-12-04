# API Scope and Capabilities

All routes use the `http://localhost:8080/api/v1` base URL. Every route is protected by JWT authentication except customer registration and login. Monetary values are JSON numbers with up to two decimal places.

## Authentication and customer accounts

| Method | Route | Access | Description |
|---|---|---|---|
| `POST` | `/auth/login` | Public | Accepts `{ "email": "...", "password": "..." }`; returns `accessToken`, `tokenType`, `expiresIn`, and `email` |
| `POST` | `/customers` | Public | Creates a customer, login, and initial account; password length is 8–72 characters |
| `GET` | `/customers/me` | JWT | Returns the authenticated customer's profile |
| `GET` | `/accounts/me` | JWT | Lists the customer's accounts and ledger-derived balances |

Send the returned token as `Authorization: Bearer <token>`. Access tokens expire after 900 seconds by default.

## Ledger and statement

| Method | Route | Headers and parameters | Description |
|---|---|---|---|
| `POST` | `/ledger/deposits` | `Idempotency-Key`; JSON `accountNumber`, `amount`, `description` | Records a simulated credit |
| `POST` | `/ledger/withdrawals` | `Idempotency-Key`; same fields | Records a simulated debit; rejected when the balance is insufficient |
| `GET` | `/ledger/statement?accountNumber=...` | — | Lists entries for an account owned by the authenticated customer |

## Internal Atlas Pix

| Method | Route | Description |
|---|---|---|
| `POST` | `/pix/keys` | Registers `keyType` (`CPF`, `EMAIL`, `PHONE`, or `RANDOM`), optional `keyValue`, and optional account number |
| `GET` | `/pix/keys` | Lists the customer's keys |
| `DELETE` | `/pix/keys/{id}` | Deactivates an owned key |
| `POST` | `/pix/transfers` | Accepts `pixKey`, `amount`, optional `description`, and optional `sourceAccountNumber`; requires `Idempotency-Key` |
| `GET` | `/pix/transfers` | Lists transfers involving the customer's accounts |
| `POST` | `/pix/charges` | Creates a request with `amount`, optional `description`, `expirationMinutes` (5–1440), and optional account number |
| `GET` | `/pix/charges/{id}` | Retrieves an owned payment request |
| `GET` | `/pix/charges/{id}/qrcode` | Returns a PNG after verifying request ownership |
| `POST` | `/pix/payments?sourceAccountNumber=...` | Accepts `{ "payload": "ATLASPIX:..." }`; requires `Idempotency-Key` |

Payments move funds only between internal Atlas accounts. There is no external key lookup, SPI integration, official Pix QR code, or connection to a financial network.

## Implemented scope

| Area | Status | Notes |
|---|---|---|
| Customers, JWT, accounts, balances, ledger, statements | Implemented | PostgreSQL persistence and ownership-based authorization |
| Deposits and withdrawals | Implemented for simulation | No real funds enter or leave the system |
| Pix keys, transfers, requests, and QR codes | Implemented internally | `ATLASPIX` is not an official BR Code |
| Cards | Not available | V1 contains base tables, but there is no controller or API workflow |
| Investments | Not available | No catalog, positions, purchase, or redemption workflow |
| Loans | Not available | No offers, underwriting, contracts, or repayment workflow |
| Profile editing and password recovery | Not implemented | No update or reset endpoint |

Database tables alone do not constitute a feature; a usable module also needs domain rules and API workflows.

## Expected HTTP errors

- `400 Bad Request`: invalid input or a value outside the validation rules.
- `401 Unauthorized`: missing or expired token, or invalid credentials.
- `403 Forbidden`: the authenticated role is not allowed to access the resource.
- `404 Not Found`: the account, request, or key is not available to that customer.
- `409 Conflict`: duplicate key, completed operation, or idempotency conflict.
- `422 Unprocessable Entity`: insufficient balance.

The client displays API errors and retains the current data when a request fails. A user-interface click alone is never treated as proof that an operation completed. Required-value validation runs before business logic.
