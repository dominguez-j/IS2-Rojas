ALTER TABLE push_installations
    ADD COLUMN IF NOT EXISTS provider VARCHAR(4) NOT NULL DEFAULT 'expo'
        CONSTRAINT ck_push_installation_provider
        CHECK (provider = 'expo' OR (provider = 'fcm' AND platform = 'android'));
