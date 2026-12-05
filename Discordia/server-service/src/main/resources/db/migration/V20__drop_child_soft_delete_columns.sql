ALTER TABLE server_members
    DROP CONSTRAINT IF EXISTS chk_server_members_deleted_by;
DROP INDEX IF EXISTS idx_server_members_server_active;
DROP INDEX IF EXISTS idx_server_members_username_active;
ALTER TABLE server_members
    DROP COLUMN IF EXISTS deleted_at,
    DROP COLUMN IF EXISTS deleted_by;

ALTER TABLE server_invitations
    DROP CONSTRAINT IF EXISTS chk_server_invitations_deleted_by;
DROP INDEX IF EXISTS idx_server_invitations_server_active;
ALTER TABLE server_invitations
    DROP COLUMN IF EXISTS deleted_at,
    DROP COLUMN IF EXISTS deleted_by;

ALTER TABLE server_bans
    DROP CONSTRAINT IF EXISTS chk_server_bans_deleted_by;
DROP INDEX IF EXISTS idx_server_bans_server_active;
ALTER TABLE server_bans
    DROP COLUMN IF EXISTS deleted_at,
    DROP COLUMN IF EXISTS deleted_by;

ALTER TABLE server_ownership_transfers
    DROP CONSTRAINT IF EXISTS chk_server_ownership_transfers_deleted_by;
DROP INDEX IF EXISTS uq_server_ownership_transfers_pending_server;
DROP INDEX IF EXISTS idx_server_ownership_transfers_pending_recipient;
ALTER TABLE server_ownership_transfers
    DROP COLUMN IF EXISTS deleted_at,
    DROP COLUMN IF EXISTS deleted_by;

CREATE UNIQUE INDEX IF NOT EXISTS uq_server_ownership_transfers_pending_server
    ON server_ownership_transfers (server_id)
    WHERE status = 'PENDING';

CREATE INDEX IF NOT EXISTS idx_server_ownership_transfers_pending_recipient
    ON server_ownership_transfers (to_username)
    WHERE status = 'PENDING';
