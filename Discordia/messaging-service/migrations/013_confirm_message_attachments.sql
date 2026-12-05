ALTER TABLE prepared_message_attachments
    ADD COLUMN IF NOT EXISTS confirmed_generation BIGINT,
    ADD COLUMN IF NOT EXISTS confirmed_at TIMESTAMPTZ;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'prepared_message_attachments'::regclass
          AND conname = 'prepared_attachment_confirmation_complete'
    ) THEN
        ALTER TABLE prepared_message_attachments
            ADD CONSTRAINT prepared_attachment_confirmation_complete CHECK (
                (confirmed_generation IS NULL AND confirmed_at IS NULL)
                OR (
                    confirmed_generation IS NOT NULL
                    AND confirmed_generation > 0
                    AND confirmed_at IS NOT NULL
                )
            );
    END IF;
END $$;
