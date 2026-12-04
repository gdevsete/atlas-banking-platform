
-- =========================================================
-- ATLAS BANKING PLATFORM
-- V1 - Initial database schema
-- PostgreSQL 18
-- =========================================================

-- 1. CUSTOMERS
CREATE TABLE customers (
                           id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                           full_name VARCHAR(150) NOT NULL,
                           cpf VARCHAR(11) NOT NULL UNIQUE,
                           email VARCHAR(180) NOT NULL UNIQUE,
                           phone VARCHAR(20),
                           birth_date DATE,
                           status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
                           created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                           updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

                           CONSTRAINT chk_customer_cpf
                               CHECK (cpf ~ '^[0-9]{11}$'),

    CONSTRAINT chk_customer_status
        CHECK (status IN ('ACTIVE', 'BLOCKED', 'INACTIVE'))
);

-- 2. USERS / AUTHENTICATION
CREATE TABLE users (
                       id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                       customer_id UUID UNIQUE REFERENCES customers(id),
                       email VARCHAR(180) NOT NULL UNIQUE,
                       password_hash VARCHAR(255) NOT NULL,
                       role VARCHAR(30) NOT NULL DEFAULT 'CUSTOMER',
                       enabled BOOLEAN NOT NULL DEFAULT TRUE,
                       created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                       updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

                       CONSTRAINT chk_user_role
                           CHECK (role IN ('CUSTOMER', 'ADMIN', 'OPERATOR'))
);

-- 3. ACCOUNTS
CREATE TABLE accounts (
                          id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                          customer_id UUID NOT NULL REFERENCES customers(id),
                          agency VARCHAR(10) NOT NULL DEFAULT '0001',
                          account_number VARCHAR(20) NOT NULL UNIQUE,
                          account_type VARCHAR(20) NOT NULL DEFAULT 'CHECKING',
                          currency CHAR(3) NOT NULL DEFAULT 'BRL',
                          status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
                          created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                          updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

                          CONSTRAINT chk_account_type
                              CHECK (account_type IN ('CHECKING', 'SAVINGS')),

                          CONSTRAINT chk_account_status
                              CHECK (status IN ('ACTIVE', 'BLOCKED', 'CLOSED')),

                          CONSTRAINT chk_account_currency
                              CHECK (currency = 'BRL')
);

-- 4. FINANCIAL TRANSACTIONS
CREATE TABLE financial_transactions (
                                        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                                        transaction_type VARCHAR(30) NOT NULL,
                                        status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
                                        amount NUMERIC(19,2) NOT NULL,
                                        description VARCHAR(255),
                                        idempotency_key VARCHAR(100) UNIQUE,
                                        reference_id UUID,
                                        created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                        completed_at TIMESTAMP WITH TIME ZONE,

                                        CONSTRAINT chk_transaction_amount
                                            CHECK (amount > 0),

                                        CONSTRAINT chk_transaction_type
                                            CHECK (transaction_type IN (
                                                                        'DEPOSIT',
                                                                        'WITHDRAWAL',
                                                                        'PIX',
                                                                        'CARD_PURCHASE',
                                                                        'INVESTMENT',
                                                                        'INVESTMENT_REDEMPTION',
                                                                        'LOAN_DISBURSEMENT',
                                                                        'LOAN_PAYMENT'
                                                )),

                                        CONSTRAINT chk_transaction_status
                                            CHECK (status IN (
                                                              'PENDING',
                                                              'PROCESSING',
                                                              'COMPLETED',
                                                              'FAILED',
                                                              'CANCELLED'
                                                ))
);

-- 5. LEDGER ENTRIES
CREATE TABLE ledger_entries (
                                id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                                transaction_id UUID NOT NULL REFERENCES financial_transactions(id),
                                account_id UUID NOT NULL REFERENCES accounts(id),
                                entry_type VARCHAR(10) NOT NULL,
                                amount NUMERIC(19,2) NOT NULL,
                                created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

                                CONSTRAINT chk_ledger_entry_type
                                    CHECK (entry_type IN ('DEBIT', 'CREDIT')),

                                CONSTRAINT chk_ledger_amount
                                    CHECK (amount > 0)
);

-- 6. PIX KEYS
CREATE TABLE pix_keys (
                          id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                          account_id UUID NOT NULL REFERENCES accounts(id),
                          key_type VARCHAR(20) NOT NULL,
                          key_value VARCHAR(255) NOT NULL UNIQUE,
                          status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
                          created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

                          CONSTRAINT chk_pix_key_type
                              CHECK (key_type IN ('CPF', 'EMAIL', 'PHONE', 'RANDOM')),

                          CONSTRAINT chk_pix_key_status
                              CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

-- 7. PIX TRANSFERS
CREATE TABLE pix_transfers (
                               id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                               transaction_id UUID NOT NULL UNIQUE
                                   REFERENCES financial_transactions(id),
                               source_account_id UUID NOT NULL REFERENCES accounts(id),
                               destination_account_id UUID NOT NULL REFERENCES accounts(id),
                               pix_key_id UUID REFERENCES pix_keys(id),
                               end_to_end_id VARCHAR(100) UNIQUE,
                               description VARCHAR(255),
                               created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

                               CONSTRAINT chk_pix_different_accounts
                                   CHECK (source_account_id <> destination_account_id)
);

-- 8. CARDS
CREATE TABLE cards (
                       id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                       account_id UUID NOT NULL REFERENCES accounts(id),
                       cardholder_name VARCHAR(150) NOT NULL,
                       last_four_digits CHAR(4) NOT NULL,
                       card_type VARCHAR(20) NOT NULL,
                       brand VARCHAR(30) NOT NULL DEFAULT 'VISA',
                       expiration_month SMALLINT NOT NULL,
                       expiration_year SMALLINT NOT NULL,
                       credit_limit NUMERIC(19,2) NOT NULL DEFAULT 0,
                       status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
                       created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

                       CONSTRAINT chk_card_type
                           CHECK (card_type IN ('DEBIT', 'CREDIT')),

                       CONSTRAINT chk_card_status
                           CHECK (status IN ('ACTIVE', 'BLOCKED', 'CANCELLED')),

                       CONSTRAINT chk_card_digits
                           CHECK (last_four_digits ~ '^[0-9]{4}$'),

    CONSTRAINT chk_card_expiration_month
        CHECK (expiration_month BETWEEN 1 AND 12),

    CONSTRAINT chk_card_credit_limit
        CHECK (credit_limit >= 0)
);

-- 9. INVESTMENT PRODUCTS
CREATE TABLE investment_products (
                                     id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                                     name VARCHAR(150) NOT NULL,
                                     product_type VARCHAR(30) NOT NULL,
                                     risk_level VARCHAR(20) NOT NULL,
                                     minimum_amount NUMERIC(19,2) NOT NULL,
                                     annual_rate NUMERIC(9,4),
                                     active BOOLEAN NOT NULL DEFAULT TRUE,
                                     created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

                                     CONSTRAINT chk_investment_type
                                         CHECK (product_type IN ('CDB', 'FIXED_INCOME', 'FUND', 'TREASURY')),

                                     CONSTRAINT chk_investment_risk
                                         CHECK (risk_level IN ('LOW', 'MEDIUM', 'HIGH')),

                                     CONSTRAINT chk_investment_minimum
                                         CHECK (minimum_amount > 0)
);

-- 10. INVESTMENT POSITIONS
CREATE TABLE investment_positions (
                                      id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                                      account_id UUID NOT NULL REFERENCES accounts(id),
                                      product_id UUID NOT NULL REFERENCES investment_products(id),
                                      invested_amount NUMERIC(19,2) NOT NULL,
                                      current_amount NUMERIC(19,2) NOT NULL,
                                      status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
                                      opened_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

                                      CONSTRAINT chk_position_invested
                                          CHECK (invested_amount > 0),

                                      CONSTRAINT chk_position_current
                                          CHECK (current_amount >= 0),

                                      CONSTRAINT chk_position_status
                                          CHECK (status IN ('ACTIVE', 'REDEEMED', 'CANCELLED'))
);

-- 11. INVESTMENT ORDERS
CREATE TABLE investment_orders (
                                   id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                                   position_id UUID NOT NULL REFERENCES investment_positions(id),
                                   transaction_id UUID NOT NULL REFERENCES financial_transactions(id),
                                   order_type VARCHAR(20) NOT NULL,
                                   amount NUMERIC(19,2) NOT NULL,
                                   created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

                                   CONSTRAINT chk_investment_order_type
                                       CHECK (order_type IN ('APPLICATION', 'REDEMPTION')),

                                   CONSTRAINT chk_investment_order_amount
                                       CHECK (amount > 0)
);

-- 12. LOANS
CREATE TABLE loans (
                       id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                       customer_id UUID NOT NULL REFERENCES customers(id),
                       account_id UUID NOT NULL REFERENCES accounts(id),
                       principal_amount NUMERIC(19,2) NOT NULL,
                       interest_rate NUMERIC(9,4) NOT NULL,
                       installments_count SMALLINT NOT NULL,
                       status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
                       requested_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                       approved_at TIMESTAMP WITH TIME ZONE,

                       CONSTRAINT chk_loan_principal
                           CHECK (principal_amount > 0),

                       CONSTRAINT chk_loan_interest
                           CHECK (interest_rate >= 0),

                       CONSTRAINT chk_loan_installments
                           CHECK (installments_count BETWEEN 1 AND 120),

                       CONSTRAINT chk_loan_status
                           CHECK (status IN (
                                             'PENDING',
                                             'APPROVED',
                                             'REJECTED',
                                             'ACTIVE',
                                             'PAID',
                                             'CANCELLED'
                               ))
);

-- 13. LOAN INSTALLMENTS
CREATE TABLE loan_installments (
                                   id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                                   loan_id UUID NOT NULL REFERENCES loans(id),
                                   installment_number SMALLINT NOT NULL,
                                   amount NUMERIC(19,2) NOT NULL,
                                   due_date DATE NOT NULL,
                                   paid_at TIMESTAMP WITH TIME ZONE,
                                   status VARCHAR(20) NOT NULL DEFAULT 'PENDING',

                                   CONSTRAINT uq_loan_installment
                                       UNIQUE (loan_id, installment_number),

                                   CONSTRAINT chk_installment_amount
                                       CHECK (amount > 0),

                                   CONSTRAINT chk_installment_number
                                       CHECK (installment_number > 0),

                                   CONSTRAINT chk_installment_status
                                       CHECK (status IN ('PENDING', 'PAID', 'OVERDUE', 'CANCELLED'))
);

-- 14. AUDIT LOGS
CREATE TABLE audit_logs (
                            id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                            user_id UUID REFERENCES users(id),
                            action VARCHAR(100) NOT NULL,
                            entity_type VARCHAR(100) NOT NULL,
                            entity_id UUID,
                            details JSONB,
                            ip_address VARCHAR(45),
                            created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- =========================================================
-- INDEXES
-- =========================================================

CREATE INDEX idx_accounts_customer
    ON accounts(customer_id);

CREATE INDEX idx_transactions_created
    ON financial_transactions(created_at DESC);

CREATE INDEX idx_transactions_status
    ON financial_transactions(status);

CREATE INDEX idx_ledger_account
    ON ledger_entries(account_id, created_at DESC);

CREATE INDEX idx_ledger_transaction
    ON ledger_entries(transaction_id);

CREATE INDEX idx_pix_source_account
    ON pix_transfers(source_account_id, created_at DESC);

CREATE INDEX idx_pix_destination_account
    ON pix_transfers(destination_account_id, created_at DESC);

CREATE INDEX idx_cards_account
    ON cards(account_id);

CREATE INDEX idx_investment_positions_account
    ON investment_positions(account_id);

CREATE INDEX idx_loans_customer
    ON loans(customer_id);

CREATE INDEX idx_installments_due
    ON loan_installments(due_date, status);

CREATE INDEX idx_audit_created
    ON audit_logs(created_at DESC);

CREATE INDEX idx_audit_entity
    ON audit_logs(entity_type, entity_id);

-- =========================================================
-- ACCOUNT BALANCE VIEW
-- =========================================================

CREATE VIEW account_balances AS
SELECT
    a.id AS account_id,
    a.customer_id,
    a.agency,
    a.account_number,
    a.currency,
    COALESCE(
            SUM(
                    CASE
                        WHEN ft.status = 'COMPLETED'
                            AND le.entry_type = 'CREDIT'
                            THEN le.amount
                        WHEN ft.status = 'COMPLETED'
                            AND le.entry_type = 'DEBIT'
                            THEN -le.amount
                        ELSE 0
                        END
            ),
            0
    )::NUMERIC(19,2) AS balance
FROM accounts a
         LEFT JOIN ledger_entries le
                   ON le.account_id = a.id
         LEFT JOIN financial_transactions ft
                   ON ft.id = le.transaction_id
GROUP BY
    a.id,
    a.customer_id,
    a.agency,
    a.account_number,
    a.currency;
