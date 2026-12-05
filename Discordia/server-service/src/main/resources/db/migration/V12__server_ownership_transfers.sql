-- Solicitudes de transferencia de propiedad de un servidor. La propiedad solo cambia
-- cuando el destinatario acepta; mientras tanto la fila queda PENDING.

CREATE TABLE server_ownership_transfers (
    transfer_id UUID PRIMARY KEY,
    server_id UUID NOT NULL,
    from_username VARCHAR(22) NOT NULL,
    to_username VARCHAR(22) NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    responded_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT fk_server_ownership_transfers_server
        FOREIGN KEY (server_id) REFERENCES servers (server_id),
    CONSTRAINT chk_server_ownership_transfers_status
        CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED')),
    CONSTRAINT chk_server_ownership_transfers_distinct_users
        CHECK (from_username <> to_username)
);

-- Una sola transferencia pendiente por servidor, también ante solicitudes concurrentes.
CREATE UNIQUE INDEX uq_server_ownership_transfers_pending_server
    ON server_ownership_transfers (server_id)
    WHERE status = 'PENDING';

CREATE INDEX idx_server_ownership_transfers_pending_recipient
    ON server_ownership_transfers (to_username)
    WHERE status = 'PENDING';
