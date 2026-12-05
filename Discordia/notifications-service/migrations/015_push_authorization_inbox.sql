CREATE TABLE IF NOT EXISTS push_authorization_inbox (
    environment VARCHAR(64) NOT NULL,
    event_id UUID NOT NULL,
    server_id UUID NOT NULL,
    channel_ids UUID[] NOT NULL,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (environment, event_id)
);

CREATE INDEX IF NOT EXISTS ix_push_authorization_inbox_server
    ON push_authorization_inbox (environment, server_id, recorded_at DESC);
