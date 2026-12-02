-- Card payment (KT1): bank exchange rate list and card / debit details of a bank transaction.
-- The card number is never stored here: only a reference to the card and the masked PAN.

CREATE TABLE exchange_rate (
    id           UUID          PRIMARY KEY,
    currency     CHAR(3)       NOT NULL UNIQUE,
    rate_to_rsd  NUMERIC(19,6) NOT NULL,
    created_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_exchange_rate_positive CHECK (rate_to_rsd > 0)
);

ALTER TABLE bank_transaction
    ADD COLUMN card_id        UUID          NULL REFERENCES card (id),
    ADD COLUMN masked_pan     VARCHAR(19)   NULL,
    ADD COLUMN debit_amount   NUMERIC(19,2) NULL,
    ADD COLUMN debit_currency CHAR(3)       NULL,
    ADD COLUMN exchange_rate  NUMERIC(19,6) NULL,
    ADD COLUMN decline_reason VARCHAR(50)   NULL;

CREATE INDEX ix_bank_transaction_card_id ON bank_transaction (card_id);
-- Used by the expiry job (CREATED requests whose expires_at has passed).
CREATE INDEX ix_payment_request_status_expires_at ON payment_request (status, expires_at);
