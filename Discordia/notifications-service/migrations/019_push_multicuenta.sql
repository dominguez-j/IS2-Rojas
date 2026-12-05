CREATE TABLE IF NOT EXISTS push_destinations (
    environment VARCHAR(64) NOT NULL,
    destination_id UUID NOT NULL,
    legacy_installation_id UUID,
    gateway_installation_id UUID,
    platform VARCHAR(7) NOT NULL,
    provider VARCHAR(7) NOT NULL,
    push_token VARCHAR(2048),
    provider_identity VARCHAR(2048),
    generation UUID NOT NULL DEFAULT gen_random_uuid(),
    updated_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (environment, destination_id),
    UNIQUE (environment, legacy_installation_id),
    UNIQUE (environment, provider, provider_identity),
    CHECK (legacy_installation_id IS NOT NULL OR gateway_installation_id IS NOT NULL),
    CHECK ((provider = 'expo' AND platform IN ('android', 'ios'))
        OR (provider = 'webpush' AND platform = 'web')),
    CHECK (provider_identity IS NULL OR push_token IS NOT NULL),
    CHECK (push_token IS NULL OR provider_identity IS NOT NULL OR legacy_installation_id IS NOT NULL)
);

CREATE TABLE IF NOT EXISTS push_installation_accounts (
    environment VARCHAR(64) NOT NULL,
    destination_id UUID NOT NULL,
    username VARCHAR(22) NOT NULL,
    session_id UUID NOT NULL,
    registration_version UUID NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    paused BOOLEAN NOT NULL DEFAULT FALSE,
    removed_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (environment, destination_id, username),
    FOREIGN KEY (environment, destination_id)
        REFERENCES push_destinations (environment, destination_id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS ix_push_installation_accounts_owner
    ON push_installation_accounts (environment, username, expires_at)
    WHERE removed_at IS NULL AND NOT paused;

CREATE INDEX IF NOT EXISTS ix_push_installation_accounts_session
    ON push_installation_accounts (environment, session_id)
    WHERE removed_at IS NULL;

-- F2 performs the final backfill and switches registration writers before enabling an environment.
CREATE TABLE IF NOT EXISTS push_multicuenta_environments (
    environment VARCHAR(64) PRIMARY KEY
);

CREATE OR REPLACE VIEW push_legacy_destination_identities AS
SELECT parsed.*,
       count(*) OVER (PARTITION BY environment, provider, provider_identity) AS identity_count
FROM (
    SELECT i.*, CASE
        WHEN provider = 'expo' THEN push_token
        WHEN pg_input_is_valid(push_token, 'jsonb') THEN CASE
            WHEN jsonb_typeof(push_token::jsonb -> 'endpoint') = 'string'
              AND push_token::jsonb ->> 'endpoint' LIKE 'https://%'
            THEN push_token::jsonb ->> 'endpoint'
        END
    END AS provider_identity
    FROM push_installations i
) parsed;

CREATE OR REPLACE VIEW push_legacy_destination_conflicts AS
SELECT environment, installation_id, CASE
    WHEN provider_identity IS NULL THEN 'invalid_provider_identity'
    ELSE 'duplicate_provider_identity'
END AS reason
FROM push_legacy_destination_identities
WHERE push_token IS NOT NULL AND (provider_identity IS NULL OR identity_count > 1);

CREATE OR REPLACE FUNCTION push_backfill_legacy_installations(target_environment VARCHAR)
RETURNS VOID AS $$
BEGIN
    LOCK TABLE push_installations IN SHARE ROW EXCLUSIVE MODE;
    IF EXISTS (SELECT 1 FROM push_multicuenta_environments WHERE environment = target_environment) THEN
        RETURN;
    END IF;

    DELETE FROM push_destinations d
    WHERE d.environment = target_environment AND d.legacy_installation_id IS NOT NULL
      AND d.gateway_installation_id IS NULL
      AND NOT EXISTS (
          SELECT 1 FROM push_installations i
          WHERE i.environment = d.environment AND i.installation_id = d.legacy_installation_id
      );

    -- Release changed or contested identities before assigning them to other destinations.
    UPDATE push_destinations d SET provider_identity = NULL
    FROM push_legacy_destination_identities i
    WHERE i.environment = target_environment AND d.environment = i.environment
      AND d.legacy_installation_id = i.installation_id AND d.gateway_installation_id IS NULL
      AND (d.provider <> i.provider OR d.provider_identity IS DISTINCT FROM
          CASE WHEN i.identity_count = 1 THEN i.provider_identity END);

    INSERT INTO push_destinations AS d (
        environment, destination_id, legacy_installation_id, platform,
        provider, push_token, provider_identity, updated_at
    )
    SELECT environment, installation_id, installation_id, platform, provider, push_token,
           CASE WHEN identity_count = 1 THEN provider_identity END, updated_at
    FROM push_legacy_destination_identities WHERE environment = target_environment
    ON CONFLICT (environment, legacy_installation_id) DO UPDATE SET
        platform = EXCLUDED.platform,
        provider = EXCLUDED.provider,
        push_token = EXCLUDED.push_token,
        provider_identity = EXCLUDED.provider_identity,
        generation = CASE
            WHEN (d.platform, d.provider, d.push_token) IS DISTINCT FROM
                 (EXCLUDED.platform, EXCLUDED.provider, EXCLUDED.push_token)
            THEN gen_random_uuid() ELSE d.generation
        END,
        updated_at = EXCLUDED.updated_at
    WHERE d.gateway_installation_id IS NULL
      AND (d.platform, d.provider, d.push_token, d.provider_identity, d.updated_at) IS DISTINCT FROM
          (EXCLUDED.platform, EXCLUDED.provider, EXCLUDED.push_token,
           EXCLUDED.provider_identity, EXCLUDED.updated_at);

    DELETE FROM push_installation_accounts a USING push_destinations d, push_installations i
    WHERE a.environment = target_environment AND a.environment = d.environment
      AND a.destination_id = d.destination_id AND d.gateway_installation_id IS NULL
      AND i.environment = d.environment AND i.installation_id = d.legacy_installation_id
      AND a.username <> i.username;

    INSERT INTO push_installation_accounts AS a (
        environment, destination_id, username, session_id, registration_version,
        expires_at, paused, removed_at, updated_at
    )
    SELECT i.environment, d.destination_id, i.username, i.session_id, i.registration_version,
           i.expires_at, i.paused, CASE WHEN i.push_token IS NULL THEN i.updated_at END, i.updated_at
    FROM push_installations i JOIN push_destinations d
      ON d.environment = i.environment AND d.legacy_installation_id = i.installation_id
    WHERE i.environment = target_environment AND d.gateway_installation_id IS NULL
    ON CONFLICT (environment, destination_id, username) DO UPDATE SET
        session_id = EXCLUDED.session_id,
        registration_version = EXCLUDED.registration_version,
        expires_at = EXCLUDED.expires_at,
        paused = EXCLUDED.paused,
        removed_at = EXCLUDED.removed_at,
        updated_at = EXCLUDED.updated_at
    WHERE (a.session_id, a.registration_version, a.expires_at, a.paused, a.removed_at, a.updated_at)
        IS DISTINCT FROM (EXCLUDED.session_id, EXCLUDED.registration_version, EXCLUDED.expires_at,
                          EXCLUDED.paused, EXCLUDED.removed_at, EXCLUDED.updated_at);
END;
$$ LANGUAGE plpgsql;

SELECT push_backfill_legacy_installations(environment)
FROM (SELECT DISTINCT environment FROM push_installations ORDER BY environment) legacy_environments;

-- Exactly one source per environment. A conflicting legacy token is kept in the old source
-- until its ownership can be resolved before cutover.
CREATE OR REPLACE VIEW push_delivery_installations AS
SELECT i.environment, i.installation_id, i.username, i.session_id, i.provider, i.push_token,
       i.registration_version AS destination_version, i.paused, i.expires_at, FALSE AS linked
FROM push_installations i
WHERE NOT EXISTS (SELECT 1 FROM push_multicuenta_environments e WHERE e.environment = i.environment)
UNION ALL
SELECT a.environment, a.destination_id, a.username, a.session_id, d.provider,
       CASE WHEN d.provider_identity IS NOT NULL THEN d.push_token END,
       d.generation, a.paused, a.expires_at, TRUE
FROM push_installation_accounts a
JOIN push_destinations d USING (environment, destination_id)
JOIN push_multicuenta_environments e USING (environment)
WHERE a.removed_at IS NULL;

CREATE OR REPLACE FUNCTION push_mark_multicuenta_account(target_environment VARCHAR, owner VARCHAR)
RETURNS VOID AS $$
    INSERT INTO push_binding_dirty_accounts (environment, username)
    SELECT e.environment, owner FROM push_multicuenta_environments e
    JOIN push_binding_projection_environments p USING (environment)
    WHERE e.environment = target_environment
    ON CONFLICT (environment, username) DO UPDATE SET username = EXCLUDED.username;
$$ LANGUAGE sql;

CREATE OR REPLACE FUNCTION push_track_account_binding() RETURNS TRIGGER AS $$
BEGIN
    IF TG_OP = 'UPDATE' THEN
        IF (OLD.environment, OLD.destination_id, OLD.username, OLD.session_id,
            OLD.paused, OLD.removed_at) IS NOT DISTINCT FROM
           (NEW.environment, NEW.destination_id, NEW.username, NEW.session_id,
            NEW.paused, NEW.removed_at)
           AND (OLD.expires_at > now()) = (NEW.expires_at > now()) THEN
            RETURN NULL;
        END IF;
    END IF;
    IF TG_OP IN ('UPDATE', 'DELETE') THEN
        PERFORM push_mark_multicuenta_account(OLD.environment, OLD.username);
    END IF;
    IF TG_OP = 'INSERT' OR (TG_OP = 'UPDATE' AND
        (OLD.environment, OLD.username) IS DISTINCT FROM (NEW.environment, NEW.username)) THEN
        PERFORM push_mark_multicuenta_account(NEW.environment, NEW.username);
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION push_track_destination_binding() RETURNS TRIGGER AS $$
BEGIN
    IF (OLD.provider_identity IS NULL) <> (NEW.provider_identity IS NULL) THEN
        PERFORM push_mark_multicuenta_account(a.environment, a.username)
        FROM push_installation_accounts a
        WHERE a.environment = NEW.environment AND a.destination_id = NEW.destination_id
          AND a.removed_at IS NULL
        ORDER BY a.username;
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE TRIGGER push_track_account_binding
AFTER INSERT OR UPDATE OR DELETE ON push_installation_accounts
FOR EACH ROW EXECUTE FUNCTION push_track_account_binding();

CREATE OR REPLACE TRIGGER push_track_destination_binding
AFTER UPDATE ON push_destinations
FOR EACH ROW EXECUTE FUNCTION push_track_destination_binding();
