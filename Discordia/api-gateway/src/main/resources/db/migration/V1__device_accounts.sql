CREATE TABLE device_installations (
    id UUID PRIMARY KEY,
    credential_hash BYTEA NOT NULL UNIQUE CHECK (octet_length(credential_hash) = 32),
    created_at TIMESTAMPTZ NOT NULL,
    last_used_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL CHECK (expires_at > last_used_at)
);

CREATE INDEX ix_device_installations_expires_at ON device_installations (expires_at);

CREATE TABLE device_account_links (
    installation_id UUID NOT NULL REFERENCES device_installations (id) ON DELETE CASCADE,
    username VARCHAR(22) NOT NULL CHECK (username ~ '^[a-z0-9._-]{3,22}$'),
    sid UUID NOT NULL UNIQUE,
    state VARCHAR(8) NOT NULL CHECK (state IN ('linked', 'removing')),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (installation_id, username)
);
