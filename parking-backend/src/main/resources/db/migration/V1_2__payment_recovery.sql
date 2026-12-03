ALTER TABLE parking_order
    ADD COLUMN request_id UUID,
    ADD COLUMN payment_attempted_at TIMESTAMPTZ,
    ADD COLUMN next_reconciliation_at TIMESTAMPTZ,
    ADD COLUMN reconciliation_lease_until TIMESTAMPTZ,
    ADD COLUMN manual_review_required BOOLEAN NOT NULL DEFAULT FALSE;

CREATE UNIQUE INDEX uq_parking_order_user_request
    ON parking_order (user_id, request_id)
    WHERE request_id IS NOT NULL;

CREATE INDEX ix_parking_order_reconciliation
    ON parking_order (next_reconciliation_at)
    WHERE status IN ('CREATED', 'PAYMENT_PENDING');
