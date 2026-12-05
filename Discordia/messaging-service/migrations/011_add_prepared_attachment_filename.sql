ALTER TABLE prepared_message_attachments
    ADD COLUMN IF NOT EXISTS filename VARCHAR(255);
