ALTER TABLE message_upload_reservation
    ADD COLUMN closed BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN confirmed_bucket TEXT,
    ADD COLUMN confirmed_generation BIGINT,
    ADD COLUMN confirmed_size_bytes BIGINT,
    ADD COLUMN object_created_at TIMESTAMPTZ,
    ADD CONSTRAINT message_upload_confirmation_complete CHECK (
        (confirmed_bucket IS NULL AND confirmed_generation IS NULL
            AND confirmed_size_bytes IS NULL AND object_created_at IS NULL)
        OR
        (confirmed_bucket IS NOT NULL AND btrim(confirmed_bucket) <> ''
            AND confirmed_generation IS NOT NULL AND confirmed_generation > 0
            AND confirmed_size_bytes IS NOT NULL AND confirmed_size_bytes BETWEEN 1 AND 30000000
            AND object_created_at IS NOT NULL)
    );
