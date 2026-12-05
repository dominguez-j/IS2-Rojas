DO $migration$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'push_installations'::regclass
          AND conname = 'ck_push_installation_platform'
    ) THEN
        ALTER TABLE push_installations
            ALTER COLUMN provider TYPE VARCHAR(7),
            ALTER COLUMN push_token TYPE VARCHAR(2048);

        ALTER TABLE push_installations
            DROP CONSTRAINT IF EXISTS ck_push_installation_provider_expo,
            DROP CONSTRAINT IF EXISTS ck_push_installation_provider,
            ADD CONSTRAINT ck_push_installation_provider
                CHECK (
                    (provider = 'expo' AND platform IN ('android', 'ios'))
                    OR (provider = 'webpush' AND platform = 'web')
                );

        ALTER TABLE push_installations
            DROP CONSTRAINT IF EXISTS push_installations_platform_check,
            ADD CONSTRAINT ck_push_installation_platform
                CHECK (platform IN ('android', 'ios', 'web'));
    END IF;
END;
$migration$;
