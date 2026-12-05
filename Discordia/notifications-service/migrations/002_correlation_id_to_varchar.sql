ALTER TABLE email_deliveries
    ALTER COLUMN correlation_id TYPE VARCHAR(100)
    USING correlation_id::text;
