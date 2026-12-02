-- Card payment (KT1): masked PAN of a transaction, transactional outbox for merchant webhooks (Z4)
-- and the STAN sequence for requests to the bank (Z5). The PSP never stores the full PAN or CVV.

ALTER TABLE psp_transaction
    ADD COLUMN masked_pan   VARCHAR(19)  NULL,
    -- Redirect URL returned by the plugin (e.g. the bank form); returned again on a repeated choice.
    ADD COLUMN redirect_url VARCHAR(500) NULL;

CREATE INDEX ix_psp_transaction_provider_reference ON psp_transaction (provider_reference);
CREATE INDEX ix_psp_transaction_stan_psp_timestamp ON psp_transaction (stan, psp_timestamp);
CREATE INDEX ix_psp_transaction_status_updated_at ON psp_transaction (status, updated_at);

CREATE TABLE outbox_event (
    id              UUID          PRIMARY KEY,
    merchant_id     UUID          NOT NULL,
    aggregate_id    UUID          NOT NULL,
    event_type      VARCHAR(50)   NOT NULL,
    payload         TEXT          NOT NULL,
    target_url      VARCHAR(500)  NOT NULL,
    status          VARCHAR(30)   NOT NULL,
    attempts        INT           NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ   NOT NULL,
    last_error      VARCHAR(500)  NULL,
    sent_at         TIMESTAMPTZ   NULL,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT fk_outbox_event_merchant FOREIGN KEY (merchant_id) REFERENCES merchant (id),
    CONSTRAINT fk_outbox_event_transaction FOREIGN KEY (aggregate_id) REFERENCES psp_transaction (id),
    CONSTRAINT ck_outbox_event_status CHECK (status IN ('PENDING', 'SENT', 'FAILED'))
);

CREATE INDEX ix_outbox_event_status_next_attempt ON outbox_event (status, next_attempt_at);
CREATE INDEX ix_outbox_event_merchant_id ON outbox_event (merchant_id);
CREATE INDEX ix_outbox_event_aggregate_id ON outbox_event (aggregate_id);

-- System Trace Audit Number for requests to the bank: 6 digits, cyclic.
CREATE SEQUENCE stan_seq MINVALUE 1 MAXVALUE 999999 CYCLE;
