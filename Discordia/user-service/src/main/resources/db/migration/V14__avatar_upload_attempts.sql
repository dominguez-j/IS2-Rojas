CREATE TABLE avatar_uploads (
    upload_id UUID PRIMARY KEY,
    username VARCHAR(22) NOT NULL REFERENCES users(username) ON DELETE CASCADE,
    request_sequence BIGINT NOT NULL CHECK (request_sequence > 0),
    content_type VARCHAR(32) NOT NULL,
    pending_bucket VARCHAR(222) NOT NULL,
    pending_object VARCHAR(1024) NOT NULL,
    requested_at TIMESTAMPTZ NOT NULL,
    url_expires_at TIMESTAMPTZ NOT NULL,
    confirmation_deadline TIMESTAMPTZ NOT NULL,
    status VARCHAR(32) NOT NULL CHECK (status IN ('UNCONFIRMED', 'VALID', 'EXPIRED', 'REJECTED')),
    status_reason VARCHAR(200),
    source_generation BIGINT,
    uploaded_at TIMESTAMPTZ,
    validated_at TIMESTAMPTZ,
    validation_outcome VARCHAR(32),
    validated_bucket VARCHAR(222),
    validated_object VARCHAR(1024),
    validated_generation BIGINT,
    validated_content_type VARCHAR(32),
    size_bytes BIGINT,
    rejection_reason VARCHAR(200),
    UNIQUE (username, request_sequence),
    UNIQUE (pending_bucket, pending_object)
);
CREATE UNIQUE INDEX avatar_one_current_per_user ON avatar_uploads(username) WHERE status = 'VALID';
CREATE INDEX avatar_pending_deadline ON avatar_uploads(confirmation_deadline) WHERE status = 'UNCONFIRMED';

CREATE TABLE avatar_validation_inbox (
    event_id UUID PRIMARY KEY,
    upload_id UUID NOT NULL REFERENCES avatar_uploads(upload_id) ON DELETE CASCADE,
    processed_at TIMESTAMPTZ NOT NULL
);

ALTER TABLE outbox_events ADD COLUMN exchange_name VARCHAR(120);
