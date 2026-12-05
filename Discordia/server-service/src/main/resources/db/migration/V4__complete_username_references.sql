ALTER TABLE servers
    ALTER COLUMN owner_username SET NOT NULL,
    ALTER COLUMN created_by TYPE VARCHAR(22) USING created_by::text,
    ALTER COLUMN updated_by TYPE VARCHAR(22) USING updated_by::text,
    ALTER COLUMN deleted_by TYPE VARCHAR(22) USING deleted_by::text;

ALTER TABLE channels
    ALTER COLUMN created_by TYPE VARCHAR(22) USING created_by::text,
    ALTER COLUMN updated_by TYPE VARCHAR(22) USING updated_by::text,
    ALTER COLUMN deleted_by TYPE VARCHAR(22) USING deleted_by::text;

ALTER TABLE server_invitations
    ALTER COLUMN created_by TYPE VARCHAR(22) USING created_by::text;

ALTER TABLE server_members
    RENAME COLUMN user_id TO username;

ALTER TABLE server_members
    ALTER COLUMN username TYPE VARCHAR(22) USING username::text;

ALTER INDEX idx_server_members_user RENAME TO idx_server_members_username;

ALTER TABLE servers
    ADD CONSTRAINT chk_servers_owner_username
        CHECK (char_length(owner_username) BETWEEN 3 AND 22 AND owner_username = lower(btrim(owner_username))),
    ADD CONSTRAINT chk_servers_created_by
        CHECK (char_length(created_by) BETWEEN 3 AND 22 AND created_by = lower(btrim(created_by))),
    ADD CONSTRAINT chk_servers_updated_by
        CHECK (updated_by IS NULL OR (char_length(updated_by) BETWEEN 3 AND 22 AND updated_by = lower(btrim(updated_by)))),
    ADD CONSTRAINT chk_servers_deleted_by
        CHECK (deleted_by IS NULL OR (char_length(deleted_by) BETWEEN 3 AND 22 AND deleted_by = lower(btrim(deleted_by))));

ALTER TABLE channels
    ADD CONSTRAINT chk_channels_created_by
        CHECK (char_length(created_by) BETWEEN 3 AND 22 AND created_by = lower(btrim(created_by))),
    ADD CONSTRAINT chk_channels_updated_by
        CHECK (updated_by IS NULL OR (char_length(updated_by) BETWEEN 3 AND 22 AND updated_by = lower(btrim(updated_by)))),
    ADD CONSTRAINT chk_channels_deleted_by
        CHECK (deleted_by IS NULL OR (char_length(deleted_by) BETWEEN 3 AND 22 AND deleted_by = lower(btrim(deleted_by))));

ALTER TABLE server_invitations
    ADD CONSTRAINT chk_server_invitations_created_by
        CHECK (char_length(created_by) BETWEEN 3 AND 22 AND created_by = lower(btrim(created_by)));

ALTER TABLE server_members
    ADD CONSTRAINT chk_server_members_username
        CHECK (char_length(username) BETWEEN 3 AND 22 AND username = lower(btrim(username)));
