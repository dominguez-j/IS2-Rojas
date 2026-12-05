ALTER TABLE prepared_message_attachments
    ADD COLUMN IF NOT EXISTS cleanup_closed BOOLEAN NOT NULL DEFAULT FALSE;
