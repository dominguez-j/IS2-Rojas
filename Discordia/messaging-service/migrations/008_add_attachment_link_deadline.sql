ALTER TABLE prepared_message_attachments
    ADD COLUMN IF NOT EXISTS link_before TIMESTAMPTZ;
