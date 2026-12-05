CREATE TABLE linked_attachment_deletion (
    deletion_id UUID PRIMARY KEY,
    upload_id UUID NOT NULL,
    message_id UUID NOT NULL,
    actor_id TEXT NOT NULL,
    scope_type TEXT NOT NULL CHECK (scope_type IN ('channel', 'dm')),
    scope_id UUID NOT NULL,
    result TEXT CHECK (result IN ('COMPLETED', 'FAILED'))
);

CREATE INDEX linked_attachment_deletion_pending_idx
    ON linked_attachment_deletion (upload_id) WHERE result IS NULL;
