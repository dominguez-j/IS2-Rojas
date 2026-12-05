CREATE TABLE avatar_upload_reservation (
    upload_id UUID PRIMARY KEY,
    owner TEXT NOT NULL,
    idempotency_key UUID NOT NULL,
    content_type VARCHAR(32) NOT NULL,
    object_key TEXT NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE (owner, idempotency_key),
    CHECK (btrim(owner) <> ''),
    CHECK (content_type IN ('image/png', 'image/jpeg', 'image/webp')),
    CHECK (object_key = 'pending/' || upload_id::text)
);

CREATE INDEX avatar_upload_reservation_expiry
    ON avatar_upload_reservation (expires_at);
