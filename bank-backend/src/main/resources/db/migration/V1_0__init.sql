-- Bank (Acquirer) initial schema (KT1 design).
-- Card data: PAN is stored only encrypted (pan_encrypted) with an HMAC index (pan_hmac)
-- for lookup and last 4 digits for display. The security code (CVV) is never stored.

CREATE TABLE account (
    id               UUID          PRIMARY KEY,
    account_number   VARCHAR(18)   NOT NULL UNIQUE,
    owner_name       VARCHAR(150)  NOT NULL,
    owner_type       VARCHAR(30)   NOT NULL,
    currency         CHAR(3)       NOT NULL,
    balance          NUMERIC(19,2) NOT NULL,
    reserved_amount  NUMERIC(19,2) NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version          BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT ck_account_owner_type CHECK (owner_type IN ('CUSTOMER', 'MERCHANT')),
    CONSTRAINT ck_account_available_funds CHECK (balance - reserved_amount >= 0)
);

CREATE TABLE bank_merchant (
    id                  UUID         PRIMARY KEY,
    merchant_id         VARCHAR(50)  NOT NULL UNIQUE,
    name                VARCHAR(150) NOT NULL,
    account_id          UUID         NOT NULL REFERENCES account (id),
    hmac_key_encrypted  TEXT         NOT NULL,
    status              VARCHAR(30)  NOT NULL,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_bank_merchant_status CHECK (status IN ('ACTIVE', 'SUSPENDED'))
);

CREATE TABLE card (
    id                UUID         PRIMARY KEY,
    account_id        UUID         NOT NULL REFERENCES account (id),
    pan_encrypted     TEXT         NOT NULL,
    pan_hmac          VARCHAR(64)  NOT NULL UNIQUE,
    pan_last4         CHAR(4)      NOT NULL,
    card_holder_name  VARCHAR(150) NOT NULL,
    expiry_month      SMALLINT     NOT NULL,
    expiry_year       SMALLINT     NOT NULL,
    brand             VARCHAR(30)  NOT NULL,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_card_expiry_month CHECK (expiry_month BETWEEN 1 AND 12)
);

CREATE TABLE payment_request (
    id                UUID          PRIMARY KEY,
    payment_id        VARCHAR(64)   NOT NULL UNIQUE,
    bank_merchant_id  UUID          NOT NULL REFERENCES bank_merchant (id),
    type              VARCHAR(30)   NOT NULL,
    amount            NUMERIC(19,2) NOT NULL,
    currency          CHAR(3)       NOT NULL,
    stan              VARCHAR(6)    NOT NULL,
    psp_timestamp     TIMESTAMPTZ   NOT NULL,
    status            VARCHAR(30)   NOT NULL,
    attempt_used      BOOLEAN       NOT NULL DEFAULT FALSE,
    expires_at        TIMESTAMPTZ   NOT NULL,
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version           BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT ck_payment_request_type CHECK (type IN ('CARD', 'QR')),
    CONSTRAINT ck_payment_request_amount CHECK (amount > 0),
    CONSTRAINT ck_payment_request_status CHECK (status IN ('CREATED', 'COMPLETED', 'EXPIRED')),
    CONSTRAINT uq_payment_request_merchant_stan_ts UNIQUE (bank_merchant_id, stan, psp_timestamp)
);

CREATE TABLE bank_transaction (
    id                     UUID          PRIMARY KEY,
    global_transaction_id  UUID          NOT NULL UNIQUE,
    payment_request_id     UUID          NOT NULL UNIQUE REFERENCES payment_request (id),
    payer_account_id       UUID          REFERENCES account (id),
    payee_account_id       UUID          NOT NULL REFERENCES account (id),
    amount                 NUMERIC(19,2) NOT NULL,
    currency               CHAR(3)       NOT NULL,
    status                 VARCHAR(30)   NOT NULL,
    acquirer_timestamp     TIMESTAMPTZ   NOT NULL,
    created_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_bank_transaction_status CHECK (status IN ('RESERVED', 'DECLINED', 'ERROR', 'REFUNDED'))
);

CREATE TABLE qr_payment (
    id                  UUID          PRIMARY KEY,
    payment_request_id  UUID          NOT NULL UNIQUE REFERENCES payment_request (id),
    payload             TEXT          NOT NULL,
    amount_rsd          NUMERIC(19,2) NOT NULL,
    exchange_rate       NUMERIC(19,6) NOT NULL,
    status              VARCHAR(30)   NOT NULL,
    paid_by_account_id  UUID          REFERENCES account (id),
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_qr_payment_status CHECK (status IN ('CREATED', 'PAID', 'EXPIRED'))
);

CREATE TABLE audit_log (
    id              UUID         PRIMARY KEY,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    actor           VARCHAR(100),
    action          VARCHAR(100) NOT NULL,
    entity_type     VARCHAR(100),
    entity_id       VARCHAR(100),
    outcome         VARCHAR(30)  NOT NULL,
    correlation_id  VARCHAR(100),
    details         TEXT,
    CONSTRAINT ck_audit_log_outcome CHECK (outcome IN ('SUCCESS', 'FAILURE'))
);

-- Indexes on foreign keys (PostgreSQL does not create them automatically).
CREATE INDEX ix_bank_merchant_account_id ON bank_merchant (account_id);
CREATE INDEX ix_card_account_id ON card (account_id);
CREATE INDEX ix_bank_transaction_payer_account_id ON bank_transaction (payer_account_id);
CREATE INDEX ix_bank_transaction_payee_account_id ON bank_transaction (payee_account_id);
CREATE INDEX ix_qr_payment_paid_by_account_id ON qr_payment (paid_by_account_id);
