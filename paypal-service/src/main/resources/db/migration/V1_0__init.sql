CREATE TABLE paypal_payment (
    id                   UUID PRIMARY KEY,
    psp_transaction_id   UUID NOT NULL UNIQUE,
    paypal_order_id      VARCHAR(100) UNIQUE,
    capture_id           VARCHAR(100),
    amount               NUMERIC(19,2) NOT NULL,
    currency             CHAR(3) NOT NULL,
    status               VARCHAR(30) NOT NULL,
    refund_id            VARCHAR(100),
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    version              BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_paypal_payment_amount CHECK (amount > 0),
    CONSTRAINT ck_paypal_payment_status CHECK (status IN ('CREATED', 'APPROVED', 'COMPLETED', 'FAILED', 'REFUNDED'))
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
