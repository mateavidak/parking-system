CREATE UNIQUE INDEX uq_qr_payment_payload ON qr_payment (payload);

ALTER TABLE qr_payment DROP CONSTRAINT ck_qr_payment_status;
ALTER TABLE qr_payment ADD CONSTRAINT ck_qr_payment_status
    CHECK (status IN ('CREATED', 'PAID', 'DECLINED', 'EXPIRED'));

CREATE TABLE bank_mobile_user (
    username VARCHAR(64) PRIMARY KEY,
    password_hash VARCHAR(100) NOT NULL,
    account_id UUID NOT NULL UNIQUE REFERENCES account (id)
);
