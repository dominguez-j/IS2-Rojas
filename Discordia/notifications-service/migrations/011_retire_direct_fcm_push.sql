DO $migration$
BEGIN
    -- A Web Push schema has already superseded the Expo-only constraint.
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'push_installations'::regclass
          AND conname IN ('ck_push_installation_provider_expo', 'ck_push_installation_platform')
    ) THEN
        -- Keep registrations out between the purge and the new constraint.
        LOCK TABLE push_installations IN ACCESS EXCLUSIVE MODE;

        DELETE FROM push_installations WHERE provider = 'fcm';

        ALTER TABLE push_installations
            DROP CONSTRAINT IF EXISTS ck_push_installation_provider,
            ADD CONSTRAINT ck_push_installation_provider_expo CHECK (provider = 'expo');
    END IF;
END;
$migration$;
