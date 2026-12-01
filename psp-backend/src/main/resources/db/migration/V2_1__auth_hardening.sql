-- Dashboard authentication hardening: token revocation, TOTP replay protection, password history.

ALTER TABLE psp_user
    ADD COLUMN token_version       INT         NOT NULL DEFAULT 0,
    ADD COLUMN mfa_last_used_step  BIGINT      NULL,
    ADD COLUMN password_changed_at TIMESTAMPTZ NULL,
    ADD COLUMN last_login_at       TIMESTAMPTZ NULL;

CREATE TABLE password_history (
    id            UUID         PRIMARY KEY,
    user_id       UUID         NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_password_history_user FOREIGN KEY (user_id) REFERENCES psp_user (id) ON DELETE CASCADE
);

CREATE INDEX ix_password_history_user_created ON password_history (user_id, created_at);
