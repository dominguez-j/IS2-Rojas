ALTER TABLE push_permission_lookups ADD COLUMN IF NOT EXISTS permission_epoch BIGINT NOT NULL DEFAULT 1;

CREATE TABLE IF NOT EXISTS push_permission_epochs (
    environment VARCHAR(64) PRIMARY KEY,
    assigned BIGINT NOT NULL DEFAULT 1,
    adopted BIGINT NOT NULL DEFAULT 1,
    CHECK (assigned >= adopted AND adopted >= 1)
);

CREATE TABLE IF NOT EXISTS push_permission_epoch_assignments (
    environment VARCHAR(64) NOT NULL,
    operation_key VARCHAR(160) NOT NULL,
    generation BIGINT NOT NULL,
    PRIMARY KEY (environment, operation_key),
    UNIQUE (environment, generation)
);

CREATE TABLE IF NOT EXISTS push_permission_reader_revisions (
    environment VARCHAR(64) NOT NULL,
    server_id UUID NOT NULL,
    generation BIGINT NOT NULL,
    revision BIGINT NOT NULL,
    PRIMARY KEY (environment, server_id, generation)
);

CREATE TABLE IF NOT EXISTS push_permission_obligations (
    environment VARCHAR(64) NOT NULL,
    event_id UUID NOT NULL,
    generation BIGINT NOT NULL,
    remaining JSONB NOT NULL,
    PRIMARY KEY (environment, event_id, generation)
);

CREATE INDEX IF NOT EXISTS ix_push_permission_obligations_remaining
    ON push_permission_obligations USING GIN (remaining)
    WHERE remaining <> '{}';

CREATE TABLE IF NOT EXISTS push_permission_outbox (
    environment VARCHAR(64) NOT NULL,
    event_id UUID NOT NULL,
    routing_key VARCHAR(128) NOT NULL,
    body JSONB NOT NULL,
    version UUID NOT NULL,
    published BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (environment, event_id)
);

CREATE INDEX IF NOT EXISTS ix_push_permission_outbox_pending
    ON push_permission_outbox (environment, event_id) WHERE NOT published;
