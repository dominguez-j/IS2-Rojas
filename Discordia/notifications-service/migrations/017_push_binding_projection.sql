CREATE TABLE IF NOT EXISTS push_binding_projection_environments (
    environment VARCHAR(64) PRIMARY KEY
);

CREATE TABLE IF NOT EXISTS push_binding_dirty_accounts (
    environment VARCHAR(64) NOT NULL,
    username VARCHAR(128) NOT NULL,
    PRIMARY KEY (environment, username)
);

CREATE TABLE IF NOT EXISTS push_binding_server_accounts (
    environment VARCHAR(64) NOT NULL,
    server_id UUID NOT NULL,
    username VARCHAR(128) NOT NULL,
    PRIMARY KEY (environment, server_id, username)
);
CREATE INDEX IF NOT EXISTS ix_push_binding_server_accounts_user
    ON push_binding_server_accounts (environment, username);

CREATE TABLE IF NOT EXISTS push_binding_effects (
    environment VARCHAR(64) NOT NULL,
    kind VARCHAR(16) NOT NULL,
    target VARCHAR(128) NOT NULL,
    desired BOOLEAN NOT NULL,
    applied BOOLEAN,
    version UUID NOT NULL,
    PRIMARY KEY (environment, kind, target)
);
CREATE INDEX IF NOT EXISTS ix_push_binding_pending_effects
    ON push_binding_effects (environment, kind, target) WHERE applied IS DISTINCT FROM desired;

CREATE INDEX IF NOT EXISTS ix_push_installations_push_owner
    ON push_installations (environment, username) WHERE push_token IS NOT NULL;

CREATE OR REPLACE FUNCTION push_track_installation_binding() RETURNS TRIGGER AS $$
BEGIN
    IF TG_OP = 'UPDATE' THEN
        IF OLD.username = NEW.username AND OLD.environment = NEW.environment
            AND OLD.paused = NEW.paused
            AND (OLD.push_token IS NULL) = (NEW.push_token IS NULL)
            AND OLD.expires_at > clock_timestamp() AND NEW.expires_at > clock_timestamp() THEN
            RETURN NULL;
        END IF;
    END IF;
    IF TG_OP IN ('DELETE', 'UPDATE') THEN
        INSERT INTO push_binding_dirty_accounts (environment, username)
        SELECT OLD.environment, OLD.username FROM push_binding_projection_environments
        WHERE environment = OLD.environment ON CONFLICT (environment, username) DO UPDATE SET username = EXCLUDED.username;
    END IF;
    IF TG_OP IN ('INSERT', 'UPDATE') THEN
        INSERT INTO push_binding_dirty_accounts (environment, username)
        SELECT NEW.environment, NEW.username FROM push_binding_projection_environments
        WHERE environment = NEW.environment ON CONFLICT (environment, username) DO UPDATE SET username = EXCLUDED.username;
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_trigger WHERE tgname = 'push_track_installation_binding'
        AND tgrelid = 'push_installations'::regclass
    ) THEN
        CREATE TRIGGER push_track_installation_binding
        AFTER INSERT OR UPDATE OR DELETE ON push_installations
        FOR EACH ROW EXECUTE FUNCTION push_track_installation_binding();
    END IF;
END;
$$;
