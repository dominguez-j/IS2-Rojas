CREATE TABLE IF NOT EXISTS push_scope_mutes (
    environment VARCHAR(64) NOT NULL,
    owner VARCHAR(22) NOT NULL,
    scope VARCHAR(7) NOT NULL CHECK (scope IN ('server', 'channel')),
    target UUID NOT NULL,
    muted_until TIMESTAMPTZ,
    PRIMARY KEY (environment, owner, scope, target)
);
CREATE TABLE IF NOT EXISTS push_server_bindings (
    environment VARCHAR(64) NOT NULL,
    server_id UUID NOT NULL,
    PRIMARY KEY (environment, server_id)
);
