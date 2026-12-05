CREATE TABLE IF NOT EXISTS push_session_revocations (
    environment VARCHAR(64) NOT NULL,
    session_id UUID NOT NULL,
    revoked_at TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (environment, session_id)
);

CREATE INDEX IF NOT EXISTS ix_push_installations_active_session
    ON push_installations (environment, session_id)
    WHERE push_token IS NOT NULL;
