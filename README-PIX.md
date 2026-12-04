# Atlas Banking: Internal Pix API Guide

This guide supplements the [main README](README.md). Atlas Pix works only between accounts registered in this application. The `ATLASPIX:<uuid>` payload is internal to this demo and is not an official Pix BR Code.

## Endpoints

| Method | Endpoint | Purpose |
|---|---|---|
| `POST` | `/api/v1/pix/keys` | Register an internal key |
| `GET` | `/api/v1/pix/keys` | List the authenticated customer's keys |
| `DELETE` | `/api/v1/pix/keys/{id}` | Deactivate an owned key |
| `POST` | `/api/v1/pix/charges` | Create a payment request |
| `GET` | `/api/v1/pix/charges/{id}` | Retrieve an owned payment request |
| `GET` | `/api/v1/pix/charges/{id}/qrcode` | Retrieve its PNG QR code |
| `POST` | `/api/v1/pix/payments` | Pay an Atlas payment request |
| `POST` | `/api/v1/pix/transfers` | Transfer to an internal key |
| `GET` | `/api/v1/pix/transfers` | List transfers involving the customer |

Protected endpoints require `Authorization: Bearer <token>`. Payments and transfers also require an `Idempotency-Key` header unique to the operation.

## Register a random key

```powershell
$headers = @{ Authorization = "Bearer $token" }
$body = @{ keyType = 'RANDOM' } | ConvertTo-Json

$key = Invoke-RestMethod `
    -Uri 'http://localhost:8080/api/v1/pix/keys' `
    -Method POST `
    -Headers $headers `
    -ContentType 'application/json; charset=utf-8' `
    -Body ([Text.Encoding]::UTF8.GetBytes($body))
```

## Create a payment request and download its QR code

```powershell
$body = @{
    amount = 25.90
    description = 'Demo payment'
    expirationMinutes = 30
} | ConvertTo-Json

$charge = Invoke-RestMethod `
    -Uri 'http://localhost:8080/api/v1/pix/charges' `
    -Method POST -Headers $headers `
    -ContentType 'application/json; charset=utf-8' `
    -Body ([Text.Encoding]::UTF8.GetBytes($body))

Invoke-WebRequest `
    -Uri "http://localhost:8080$($charge.qrCodeUrl)" `
    -Headers $headers `
    -OutFile '.\atlas-pix-qrcode.png'
```

## Pay a payment request

Use a different Atlas account with sufficient balance. The API debits the authenticated account and credits the account that owns the request.

```powershell
$paymentHeaders = @{
    Authorization = "Bearer $token"
    'Idempotency-Key' = [guid]::NewGuid().ToString()
}
$body = @{ payload = $charge.payload } | ConvertTo-Json

Invoke-RestMethod `
    -Uri 'http://localhost:8080/api/v1/pix/payments' `
    -Method POST -Headers $paymentHeaders `
    -ContentType 'application/json; charset=utf-8' `
    -Body ([Text.Encoding]::UTF8.GetBytes($body))
```

## Transfer to an internal key

```powershell
$transferHeaders = @{
    Authorization = "Bearer $token"
    'Idempotency-Key' = [guid]::NewGuid().ToString()
}
$body = @{
    pixKey = 'DESTINATION_INTERNAL_KEY'
    amount = 10.00
    description = 'Demo transfer'
} | ConvertTo-Json

Invoke-RestMethod `
    -Uri 'http://localhost:8080/api/v1/pix/transfers' `
    -Method POST -Headers $transferHeaders `
    -ContentType 'application/json; charset=utf-8' `
    -Body ([Text.Encoding]::UTF8.GetBytes($body))
```

The backend verifies account ownership, locks both accounts, checks the balance, and writes the debit and credit in one PostgreSQL transaction. Atlas QR codes are not accepted by real banks, wallets, or external Pix applications.
