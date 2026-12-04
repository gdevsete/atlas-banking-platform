
-- =========================================================
-- ATLAS BANKING PLATFORM
-- V2 - Fix account currency and recreate balance view
-- PostgreSQL 18
-- =========================================================

-- 1. Remove a view anterior, caso exista.
DROP VIEW IF EXISTS account_balances;

-- 2. Corrige o tipo da moeda para VARCHAR(3).
ALTER TABLE accounts
ALTER COLUMN currency TYPE VARCHAR(3)
    USING currency::VARCHAR(3);

-- 3. Recria a view de saldos das contas.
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

-- =========================================================
-- END V2
-- =========================================================
