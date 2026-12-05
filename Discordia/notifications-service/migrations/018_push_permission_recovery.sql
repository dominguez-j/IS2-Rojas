CREATE TABLE IF NOT EXISTS push_permission_recovery (
    environment VARCHAR(64) NOT NULL,
    kind VARCHAR(16) NOT NULL,
    bucket BIGINT NOT NULL,
    cutoff TIMESTAMPTZ NOT NULL,
    cursor VARCHAR(128) NOT NULL DEFAULT '',
    token UUID,
    lease_until TIMESTAMPTZ,
    completed BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (environment, kind)
);

CREATE INDEX IF NOT EXISTS ix_push_installations_recovery_owner
    ON push_installations (environment, username, expires_at)
    WHERE push_token IS NOT NULL AND NOT paused;

ALTER TABLE push_binding_dirty_accounts
    ADD COLUMN IF NOT EXISTS refresh_memberships BOOLEAN NOT NULL DEFAULT FALSE;
