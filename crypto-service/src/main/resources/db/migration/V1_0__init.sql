CREATE TABLE crypto_payment (
    id                   UUID PRIMARY KEY,
    psp_transaction_id   UUID NOT NULL UNIQUE,
    network              VARCHAR(30) NOT NULL,
    wallet_address       VARCHAR(100) NOT NULL,
    fiat_amount          NUMERIC(19,2) NOT NULL,
    fiat_currency        CHAR(3) NOT NULL,
    crypto_currency      VARCHAR(10) NOT NULL,
    crypto_amount        NUMERIC(36,18) NOT NULL,
    exchange_rate        NUMERIC(36,18) NOT NULL,
    tx_hash              VARCHAR(100) UNIQUE,
    sender_address       VARCHAR(100),
    confirmations        INT NOT NULL DEFAULT 0,
    status               VARCHAR(30) NOT NULL,
    refund_tx_hash       VARCHAR(100),
    expires_at           TIMESTAMPTZ NOT NULL,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    version              BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_crypto_payment_status CHECK (status IN ('AWAITING_PAYMENT', 'CONFIRMING', 'CONFIRMED', 'EXPIRED', 'REFUNDED'))
);

CREATE TABLE audit_log (
    id                   UUID PRIMARY KEY,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    actor                VARCHAR(100),
    action               VARCHAR(100) NOT NULL,
    entity_type          VARCHAR(100),
    entity_id            VARCHAR(100),
    outcome              VARCHAR(30) NOT NULL,
    correlation_id       VARCHAR(100),
    details              TEXT,
    CONSTRAINT ck_audit_log_outcome CHECK (outcome IN ('SUCCESS', 'FAILURE'))
);
