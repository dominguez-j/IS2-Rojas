CREATE TABLE message_attachment_cleanup_dispatch (
    upload_id UUID PRIMARY KEY REFERENCES message_upload_reservation(upload_id),
    eligible_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX message_attachment_cleanup_dispatch_eligible_idx
    ON message_attachment_cleanup_dispatch (eligible_at, upload_id);
