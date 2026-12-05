CREATE TABLE IF NOT EXISTS push_installations (
    environment VARCHAR(64) NOT NULL,
    installation_id UUID NOT NULL,
    username VARCHAR(22) NOT NULL,
    session_id UUID NOT NULL,
    platform VARCHAR(7) NOT NULL CHECK (platform IN ('android', 'ios')),
    push_token VARCHAR(256),
    registration_version UUID NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (environment, installation_id),
    CONSTRAINT uq_push_installation_token UNIQUE (environment, push_token)
);
