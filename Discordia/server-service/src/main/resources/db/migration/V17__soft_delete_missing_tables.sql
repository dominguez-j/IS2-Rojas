-- El borrado masivo de un servidor marca como borradas todas sus filas.
-- Estas cuatro tablas todavía no tenían columnas de auditoría para soft delete.

ALTER TABLE server_members
    ADD COLUMN deleted_at TIMESTAMP,
    ADD COLUMN deleted_by VARCHAR(22),
    ADD CONSTRAINT chk_server_members_deleted_by
        CHECK (deleted_by IS NULL OR (char_length(deleted_by) BETWEEN 3 AND 22 AND deleted_by = lower(btrim(deleted_by))));

CREATE INDEX idx_server_members_server_active
    ON server_members (server_id)
    WHERE deleted_at IS NULL;

CREATE INDEX idx_server_members_username_active
    ON server_members (username)
    WHERE deleted_at IS NULL;

ALTER TABLE server_invitations
    ADD COLUMN deleted_at TIMESTAMP,
    ADD COLUMN deleted_by VARCHAR(22),
    ADD CONSTRAINT chk_server_invitations_deleted_by
        CHECK (deleted_by IS NULL OR (char_length(deleted_by) BETWEEN 3 AND 22 AND deleted_by = lower(btrim(deleted_by))));

CREATE INDEX idx_server_invitations_server_active
    ON server_invitations (server_id)
    WHERE deleted_at IS NULL;

ALTER TABLE server_bans
    ADD COLUMN deleted_at TIMESTAMP,
    ADD COLUMN deleted_by VARCHAR(22),
    ADD CONSTRAINT chk_server_bans_deleted_by
        CHECK (deleted_by IS NULL OR (char_length(deleted_by) BETWEEN 3 AND 22 AND deleted_by = lower(btrim(deleted_by))));

CREATE INDEX idx_server_bans_server_active
    ON server_bans (server_id)
    WHERE deleted_at IS NULL;

ALTER TABLE server_ownership_transfers
    ADD COLUMN deleted_at TIMESTAMP,
    ADD COLUMN deleted_by VARCHAR(22),
    ADD CONSTRAINT chk_server_ownership_transfers_deleted_by
        CHECK (deleted_by IS NULL OR (char_length(deleted_by) BETWEEN 3 AND 22 AND deleted_by = lower(btrim(deleted_by))));

-- Una transferencia pendiente dada de baja no debe bloquear una nueva.
DROP INDEX uq_server_ownership_transfers_pending_server;
CREATE UNIQUE INDEX uq_server_ownership_transfers_pending_server
    ON server_ownership_transfers (server_id)
    WHERE status = 'PENDING' AND deleted_at IS NULL;

DROP INDEX idx_server_ownership_transfers_pending_recipient;
CREATE INDEX idx_server_ownership_transfers_pending_recipient
    ON server_ownership_transfers (to_username)
    WHERE status = 'PENDING' AND deleted_at IS NULL;
