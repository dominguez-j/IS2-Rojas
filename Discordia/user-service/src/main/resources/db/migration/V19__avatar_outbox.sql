-- Aislar publicaciones de avatar sin cambiar ni borrar el outbox compartido.
ALTER TABLE avatar_uploads ADD COLUMN cancelled_at TIMESTAMPTZ;
UPDATE avatar_uploads SET cancelled_at = requested_at
 WHERE status = 'EXPIRED' AND status_reason = 'REMOVED';

-- Retirar obligaciones legacy inválidas sin declararlas completadas ni perder auditoría.
ALTER TABLE avatar_deletions ADD COLUMN withdrawn_at TIMESTAMPTZ;

CREATE TABLE avatar_outbox (
    event_id UUID PRIMARY KEY,
    deletion_id UUID NOT NULL REFERENCES avatar_deletions(deletion_id),
    event_type VARCHAR(80) NOT NULL,
    exchange_name VARCHAR(120) NOT NULL,
    routing_key VARCHAR(120) NOT NULL,
    payload TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    published_at TIMESTAMPTZ,
    next_attempt_at TIMESTAMPTZ NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    lease_token UUID,
    lease_until TIMESTAMPTZ,
    CHECK ((lease_token IS NULL) = (lease_until IS NULL)),
    CHECK (published_at IS NULL OR lease_token IS NULL)
);
CREATE INDEX avatar_outbox_pending ON avatar_outbox(next_attempt_at, event_id)
 WHERE published_at IS NULL;
CREATE INDEX avatar_deletion_upload ON avatar_deletions(upload_id);
CREATE TABLE avatar_outbox_legacy_source (
    event_id UUID NOT NULL REFERENCES avatar_outbox(event_id),
    source_event_id UUID NOT NULL UNIQUE REFERENCES outbox_events(event_id),
    PRIMARY KEY(event_id, source_event_id)
);
CREATE INDEX avatar_unresolved_deadline ON avatar_uploads(confirmation_deadline, upload_id)
 WHERE validation_outcome IS NULL;
