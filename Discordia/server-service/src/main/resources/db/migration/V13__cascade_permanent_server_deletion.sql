-- La eliminación ordinaria del owner continúa siendo lógica. Este cascade se usa únicamente
-- cuando el endpoint de backoffice borra físicamente la fila de servers.

ALTER TABLE servers DROP CONSTRAINT fk_servers_default_role;
ALTER TABLE servers
    ADD CONSTRAINT fk_servers_default_role
    FOREIGN KEY (default_role_id) REFERENCES roles(role_id) ON DELETE SET NULL;

ALTER TABLE server_invitations DROP CONSTRAINT fk_server_invitations_server;
ALTER TABLE server_invitations
    ADD CONSTRAINT fk_server_invitations_server
    FOREIGN KEY (server_id) REFERENCES servers(server_id) ON DELETE CASCADE;

ALTER TABLE server_members DROP CONSTRAINT fk_server_members_server;
ALTER TABLE server_members
    ADD CONSTRAINT fk_server_members_server
    FOREIGN KEY (server_id) REFERENCES servers(server_id) ON DELETE CASCADE;

ALTER TABLE categories DROP CONSTRAINT fk_categories_server;
ALTER TABLE categories
    ADD CONSTRAINT fk_categories_server
    FOREIGN KEY (server_id) REFERENCES servers(server_id) ON DELETE CASCADE;

ALTER TABLE channels DROP CONSTRAINT fk_channels_server;
ALTER TABLE channels
    ADD CONSTRAINT fk_channels_server
    FOREIGN KEY (server_id) REFERENCES servers(server_id) ON DELETE CASCADE;

ALTER TABLE channels DROP CONSTRAINT fk_channels_category;
ALTER TABLE channels
    ADD CONSTRAINT fk_channels_category
    FOREIGN KEY (category_id) REFERENCES categories(category_id) ON DELETE SET NULL;

ALTER TABLE roles DROP CONSTRAINT fk_roles_server;
ALTER TABLE roles
    ADD CONSTRAINT fk_roles_server
    FOREIGN KEY (server_id) REFERENCES servers(server_id) ON DELETE CASCADE;

ALTER TABLE members_roles DROP CONSTRAINT fk_members_roles_member;
ALTER TABLE members_roles
    ADD CONSTRAINT fk_members_roles_member
    FOREIGN KEY (server_id, member_username)
    REFERENCES server_members(server_id, username) ON DELETE CASCADE;

ALTER TABLE members_roles DROP CONSTRAINT fk_members_roles_role;
ALTER TABLE members_roles
    ADD CONSTRAINT fk_members_roles_role
    FOREIGN KEY (role_id) REFERENCES roles(role_id) ON DELETE CASCADE;

ALTER TABLE permissions_roles DROP CONSTRAINT fk_permissions_roles_role;
ALTER TABLE permissions_roles
    ADD CONSTRAINT fk_permissions_roles_role
    FOREIGN KEY (role_id) REFERENCES roles(role_id) ON DELETE CASCADE;

ALTER TABLE server_bans DROP CONSTRAINT fk_server_bans_server;
ALTER TABLE server_bans
    ADD CONSTRAINT fk_server_bans_server
    FOREIGN KEY (server_id) REFERENCES servers(server_id) ON DELETE CASCADE;

ALTER TABLE server_ownership_transfers
    DROP CONSTRAINT fk_server_ownership_transfers_server;
ALTER TABLE server_ownership_transfers
    ADD CONSTRAINT fk_server_ownership_transfers_server
    FOREIGN KEY (server_id) REFERENCES servers(server_id) ON DELETE CASCADE;
