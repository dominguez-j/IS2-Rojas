ALTER TABLE message_upload_reservation
    ADD COLUMN download_revoked BOOLEAN NOT NULL DEFAULT FALSE;
