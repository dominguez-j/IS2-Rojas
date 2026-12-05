CREATE TABLE message_upload_reservation (
    upload_id UUID PRIMARY KEY,
    actor_id TEXT NOT NULL,
    idempotency_key UUID NOT NULL,
    server_id UUID,
    scope_id UUID NOT NULL,
    filename TEXT NOT NULL,
    object_key TEXT NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    UNIQUE (actor_id, idempotency_key),
    CHECK (btrim(actor_id) <> '' AND btrim(filename) <> '')
);
