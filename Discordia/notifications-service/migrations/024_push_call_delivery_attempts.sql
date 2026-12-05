CREATE TABLE IF NOT EXISTS push_call_delivery_attempts (
    environment VARCHAR(64) NOT NULL,
    call_id UUID NOT NULL,
    destination_id UUID NOT NULL,
    username VARCHAR(22) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (environment, call_id, destination_id, username)
);

CREATE INDEX IF NOT EXISTS ix_push_call_delivery_attempts_expiry
    ON push_call_delivery_attempts (environment, expires_at);
