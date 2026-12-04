
-- =========================================================
-- ATLAS BANKING PLATFORM
-- V3 - PIX charges
-- PostgreSQL 18
-- =========================================================

CREATE TABLE pix_charges (
                             id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

                             account_id UUID NOT NULL
                                 REFERENCES accounts(id),

                             amount NUMERIC(19,2) NOT NULL,

                             description VARCHAR(255),

                             payload VARCHAR(500) NOT NULL UNIQUE,

                             status VARCHAR(20) NOT NULL DEFAULT 'PENDING',

                             expires_at TIMESTAMP WITH TIME ZONE NOT NULL,

                             transaction_id UUID UNIQUE
                                 REFERENCES financial_transactions(id),

                             created_at TIMESTAMP WITH TIME ZONE NOT NULL
                                 DEFAULT CURRENT_TIMESTAMP,

                             paid_at TIMESTAMP WITH TIME ZONE,

                             CONSTRAINT chk_pix_charge_amount
                                 CHECK (amount > 0),

                             CONSTRAINT chk_pix_charge_status
                                 CHECK (status IN (
                                                   'PENDING',
                                                   'PAID',
                                                   'EXPIRED',
                                                   'CANCELLED'
                                     ))
);

CREATE INDEX idx_pix_charges_account
    ON pix_charges(account_id, created_at DESC);

CREATE INDEX idx_pix_charges_status_expiration
    ON pix_charges(status, expires_at);

CREATE INDEX idx_pix_charges_transaction
    ON pix_charges(transaction_id);

-- =========================================================
-- END V3
-- =========================================================
