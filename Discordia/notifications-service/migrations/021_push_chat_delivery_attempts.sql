CREATE TABLE IF NOT EXISTS push_chat_delivery_attempts (
    environment VARCHAR(64) NOT NULL,
    scope VARCHAR(7) NOT NULL CHECK (scope IN ('dm', 'channel')),
    message_id UUID NOT NULL,
    destination_id UUID NOT NULL,
    username VARCHAR(22) NOT NULL,
    attempted_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (environment, scope, message_id, destination_id, username)
);

CREATE INDEX IF NOT EXISTS ix_push_chat_delivery_attempts_retention
    ON push_chat_delivery_attempts (environment, attempted_at);
