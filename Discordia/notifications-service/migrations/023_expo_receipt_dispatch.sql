ALTER TABLE expo_receipt_tasks
    ADD COLUMN IF NOT EXISTS dispatch_token UUID,
    ADD COLUMN IF NOT EXISTS dispatch_until TIMESTAMPTZ
        CHECK ((dispatch_token IS NULL) = (dispatch_until IS NULL));
