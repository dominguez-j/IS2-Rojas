ALTER TABLE channel_role_permissions
    DROP CONSTRAINT fk_channel_role_permissions_channel;

ALTER TABLE channel_role_permissions
    ADD CONSTRAINT fk_channel_role_permissions_channel
        FOREIGN KEY (channel_id) REFERENCES channels(channel_id) ON DELETE CASCADE;

ALTER TABLE channel_role_permissions
    DROP CONSTRAINT fk_channel_role_permissions_role;

ALTER TABLE channel_role_permissions
    ADD CONSTRAINT fk_channel_role_permissions_role
        FOREIGN KEY (role_id) REFERENCES roles(role_id) ON DELETE CASCADE;

DELETE FROM channels
WHERE deleted_at IS NOT NULL;

DELETE FROM categories
WHERE deleted_at IS NOT NULL;
