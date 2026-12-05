ALTER TABLE message_attachment_cleanup_dispatch
    ADD COLUMN next_dispatch_at TIMESTAMPTZ NOT NULL DEFAULT statement_timestamp(),
    ADD COLUMN dispatch_token UUID,
    ADD COLUMN dispatch_lease_until TIMESTAMPTZ,
    ADD COLUMN last_confirmed_at TIMESTAMPTZ,
    ADD CONSTRAINT message_attachment_cleanup_dispatch_lease_complete
        CHECK ((dispatch_token IS NULL) = (dispatch_lease_until IS NULL));

CREATE INDEX message_attachment_cleanup_dispatch_due_idx
    ON message_attachment_cleanup_dispatch (next_dispatch_at, upload_id);

CREATE TABLE message_attachment_cleanup_recovery (
    id BOOLEAN PRIMARY KEY CHECK (id),
    next_scan_at TIMESTAMPTZ NOT NULL
);

INSERT INTO message_attachment_cleanup_recovery (id, next_scan_at)
VALUES (TRUE, statement_timestamp());
