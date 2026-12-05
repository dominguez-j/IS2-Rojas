ALTER TABLE messages
    DROP CONSTRAINT chk_messages_content_len,
    ADD CONSTRAINT chk_messages_content_len CHECK (char_length(content) <= 2000);
