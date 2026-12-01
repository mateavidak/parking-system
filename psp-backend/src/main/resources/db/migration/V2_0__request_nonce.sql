-- Replay protection for merchant API requests (X-Nonce). Expired rows are removed by a scheduled job.

CREATE TABLE request_nonce (
    merchant_id UUID         NOT NULL,
    nonce       VARCHAR(100) NOT NULL,
    expires_at  TIMESTAMPTZ  NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT pk_request_nonce PRIMARY KEY (merchant_id, nonce),
    CONSTRAINT fk_request_nonce_merchant FOREIGN KEY (merchant_id) REFERENCES merchant (id)
);

CREATE INDEX ix_request_nonce_expires_at ON request_nonce (expires_at);
