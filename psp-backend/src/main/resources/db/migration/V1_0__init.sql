-- PSP database schema (KT1 design). Tables are created in foreign key order.

CREATE TABLE merchant (
    id                       UUID         PRIMARY KEY,
    merchant_code            VARCHAR(50)  NOT NULL,
    name                     VARCHAR(150) NOT NULL,
    success_url              VARCHAR(500) NULL,
    failed_url               VARCHAR(500) NULL,
    error_url                VARCHAR(500) NULL,
    webhook_url              VARCHAR(500) NULL,
    api_key_hash             VARCHAR(255) NOT NULL,
    webhook_secret_encrypted TEXT         NOT NULL,
    status                   VARCHAR(30)  NOT NULL,
    created_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version                  BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uk_merchant_merchant_code UNIQUE (merchant_code),
    CONSTRAINT uk_merchant_name UNIQUE (name),
    CONSTRAINT ck_merchant_status CHECK (status IN ('ACTIVE', 'SUSPENDED'))
);

CREATE TABLE psp_user (
    id                   UUID         PRIMARY KEY,
    username             VARCHAR(100) NOT NULL,
    email                VARCHAR(255) NOT NULL,
    password_hash        VARCHAR(255) NOT NULL,
    role                 VARCHAR(30)  NOT NULL,
    merchant_id          UUID         NULL,
    must_change_password BOOLEAN      NOT NULL DEFAULT TRUE,
    mfa_enabled          BOOLEAN      NOT NULL DEFAULT FALSE,
    mfa_secret_encrypted TEXT         NULL,
    failed_login_count   INT          NOT NULL DEFAULT 0,
    locked_until         TIMESTAMPTZ  NULL,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_psp_user_username UNIQUE (username),
    CONSTRAINT uk_psp_user_email UNIQUE (email),
    CONSTRAINT fk_psp_user_merchant FOREIGN KEY (merchant_id) REFERENCES merchant (id),
    CONSTRAINT ck_psp_user_role CHECK (role IN ('SUPER_ADMIN', 'MERCHANT_ADMIN')),
    CONSTRAINT ck_psp_user_role_merchant CHECK (
        (role = 'SUPER_ADMIN' AND merchant_id IS NULL)
        OR (role = 'MERCHANT_ADMIN' AND merchant_id IS NOT NULL))
);

CREATE TABLE payment_method (
    id          UUID         PRIMARY KEY,
    code        VARCHAR(30)  NOT NULL,
    name        VARCHAR(100) NOT NULL,
    plugin_type VARCHAR(30)  NOT NULL,
    base_url    VARCHAR(500) NULL,
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_payment_method_code UNIQUE (code),
    CONSTRAINT ck_payment_method_plugin_type CHECK (plugin_type IN ('INTERNAL', 'REMOTE')),
    CONSTRAINT ck_payment_method_base_url CHECK (plugin_type = 'INTERNAL' OR base_url IS NOT NULL)
);

CREATE TABLE merchant_payment_method (
    id                UUID        PRIMARY KEY,
    merchant_id       UUID        NOT NULL,
    payment_method_id UUID        NOT NULL,
    active            BOOLEAN     NOT NULL,
    config_encrypted  TEXT        NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    version           BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT fk_mpm_merchant FOREIGN KEY (merchant_id) REFERENCES merchant (id),
    CONSTRAINT fk_mpm_payment_method FOREIGN KEY (payment_method_id) REFERENCES payment_method (id),
    CONSTRAINT uk_mpm_merchant_payment_method UNIQUE (merchant_id, payment_method_id)
);

CREATE TABLE psp_transaction (
    id                    UUID          PRIMARY KEY,
    merchant_id           UUID          NOT NULL,
    merchant_order_id     UUID          NOT NULL,
    merchant_timestamp    TIMESTAMPTZ   NOT NULL,
    amount                NUMERIC(19,2) NOT NULL,
    currency              CHAR(3)       NOT NULL,
    status                VARCHAR(30)   NOT NULL,
    payment_method_code   VARCHAR(30)   NULL,
    payment_token_hash    VARCHAR(64)   NOT NULL,
    expires_at            TIMESTAMPTZ   NOT NULL,
    stan                  VARCHAR(6)    NULL,
    psp_timestamp         TIMESTAMPTZ   NULL,
    provider_reference    VARCHAR(255)  NULL,
    global_transaction_id VARCHAR(255)  NULL,
    acquirer_timestamp    TIMESTAMPTZ   NULL,
    created_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version               BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT fk_psp_transaction_merchant FOREIGN KEY (merchant_id) REFERENCES merchant (id),
    CONSTRAINT uk_psp_transaction_payment_token_hash UNIQUE (payment_token_hash),
    CONSTRAINT uk_psp_transaction_merchant_order UNIQUE (merchant_id, merchant_order_id),
    CONSTRAINT ck_psp_transaction_amount CHECK (amount > 0),
    CONSTRAINT ck_psp_transaction_status CHECK (status IN
        ('CREATED', 'PENDING', 'SUCCESS', 'FAILED', 'ERROR', 'EXPIRED', 'REFUNDED'))
);

CREATE TABLE audit_log (
    id             UUID         PRIMARY KEY,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    actor          VARCHAR(100) NULL,
    action         VARCHAR(100) NOT NULL,
    entity_type    VARCHAR(100) NULL,
    entity_id      VARCHAR(100) NULL,
    outcome        VARCHAR(30)  NOT NULL,
    correlation_id VARCHAR(100) NULL,
    details        TEXT         NULL,
    CONSTRAINT ck_audit_log_outcome CHECK (outcome IN ('SUCCESS', 'FAILURE'))
);
