CREATE TABLE IF NOT EXISTS prepared_message_attachments (
    upload_id UUID PRIMARY KEY,
    author_username VARCHAR(22) NOT NULL,
    scope_type VARCHAR(16) NOT NULL CHECK (scope_type IN ('channel', 'dm')),
    scope_id UUID NOT NULL,
    consumed BOOLEAN NOT NULL DEFAULT FALSE
);

ALTER TABLE messages
    ADD COLUMN IF NOT EXISTS attachment_upload_id UUID UNIQUE
        REFERENCES prepared_message_attachments (upload_id);
