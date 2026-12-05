CREATE TABLE server_invitations (
    invitation_id UUID PRIMARY KEY DEFAULT uuidv7(),
    server_id UUID NOT NULL,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    created_by UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE,
    max_uses INTEGER,
    use_count INTEGER NOT NULL DEFAULT 0,
    revoked_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT fk_server_invitations_server
        FOREIGN KEY (server_id) REFERENCES servers(server_id),
    CONSTRAINT chk_server_invitations_max_uses
        CHECK (max_uses IS NULL OR max_uses > 0),
    CONSTRAINT chk_server_invitations_use_count
        CHECK (use_count >= 0)
);

CREATE INDEX idx_server_invitations_server
    ON server_invitations (server_id);
