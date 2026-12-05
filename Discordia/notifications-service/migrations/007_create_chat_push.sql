CREATE TABLE IF NOT EXISTS push_user_mutes (
    environment VARCHAR(64) NOT NULL,
    owner VARCHAR(22) NOT NULL,
    target VARCHAR(22) NOT NULL,
    muted_until TIMESTAMPTZ,
    PRIMARY KEY (environment, owner, target)
);

CREATE TABLE IF NOT EXISTS push_dm_bindings (
    environment VARCHAR(64) NOT NULL,
    username VARCHAR(22) NOT NULL,
    PRIMARY KEY (environment, username)
);

CREATE INDEX IF NOT EXISTS ix_push_installations_active_recipient
    ON push_installations (environment, username, expires_at)
    WHERE push_token IS NOT NULL;
