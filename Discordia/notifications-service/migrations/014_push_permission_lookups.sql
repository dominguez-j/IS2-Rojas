CREATE TABLE IF NOT EXISTS push_permission_generations (
    environment VARCHAR(64) NOT NULL,
    kind VARCHAR(16) NOT NULL,
    owner VARCHAR(128) NOT NULL,
    generation UUID NOT NULL,
    PRIMARY KEY (environment, kind, owner)
);

CREATE TABLE IF NOT EXISTS push_permission_lookups (
    environment VARCHAR(64) NOT NULL,
    kind VARCHAR(16) NOT NULL,
    owner VARCHAR(128) NOT NULL,
    subject VARCHAR(36) NOT NULL,
    generation UUID NOT NULL,
    snapshot JSONB,
    snapshot_expires_at TIMESTAMPTZ,
    source_revision BIGINT,
    candidate_revision BIGINT,
    request_id UUID,
    previous_request_id UUID,
    trigger_id UUID,
    deadline TIMESTAMPTZ,
    published BOOLEAN NOT NULL DEFAULT FALSE,
    suspect BOOLEAN NOT NULL DEFAULT FALSE,
    cursors JSONB NOT NULL DEFAULT '[]',
    collected JSONB NOT NULL DEFAULT '[]',
    pending JSONB NOT NULL DEFAULT '{}',
    PRIMARY KEY (environment, kind, owner, subject),
    FOREIGN KEY (environment, kind, owner)
        REFERENCES push_permission_generations (environment, kind, owner)
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_push_permission_lookup_request
    ON push_permission_lookups (environment, request_id) WHERE request_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS ix_push_permission_lookup_deadline
    ON push_permission_lookups (environment, deadline) WHERE deadline IS NOT NULL;

CREATE INDEX IF NOT EXISTS ix_push_permission_lookup_snapshot_expiry
    ON push_permission_lookups (environment, snapshot_expires_at)
    WHERE snapshot_expires_at IS NOT NULL;
