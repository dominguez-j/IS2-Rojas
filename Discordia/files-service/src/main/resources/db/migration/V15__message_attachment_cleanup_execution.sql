ALTER TABLE message_attachment_cleanup_dispatch
    ALTER COLUMN next_dispatch_at DROP NOT NULL,
    ADD COLUMN closure_state TEXT NOT NULL DEFAULT 'AWAITING_CLOSURE'
        CHECK (closure_state IN ('AWAITING_CLOSURE', 'CLOSED', 'LINKED', 'CONFLICT', 'FAILED')),
    ADD COLUMN next_attempt_at TIMESTAMPTZ,
    ADD COLUMN execution_token UUID,
    ADD COLUMN execution_lease_until TIMESTAMPTZ,
    ADD COLUMN execution_failures INTEGER NOT NULL DEFAULT 0 CHECK (execution_failures BETWEEN 0 AND 5),
    ADD CONSTRAINT message_attachment_cleanup_execution_lease_complete
        CHECK ((execution_token IS NULL) = (execution_lease_until IS NULL));

CREATE TABLE message_attachment_cleanup_generation (
    upload_id UUID NOT NULL REFERENCES message_attachment_cleanup_dispatch(upload_id),
    bucket TEXT NOT NULL CHECK (btrim(bucket) <> ''),
    generation BIGINT NOT NULL CHECK (generation >= 0),
    state TEXT NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING', 'DONE', 'FAILED')),
    PRIMARY KEY (upload_id, bucket, generation)
);

CREATE INDEX message_attachment_cleanup_pending_generation_idx
    ON message_attachment_cleanup_generation (upload_id, generation, bucket) WHERE state = 'PENDING';
