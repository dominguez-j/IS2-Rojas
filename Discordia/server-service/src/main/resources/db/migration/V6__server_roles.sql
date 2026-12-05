-- Roles locales de servidor y su asignacion a miembros.
-- Se sigue el patron de auditoria de categories: created_by/updated_by NOT NULL,
-- deleted_by nullable, y borrado logico con deleted_at.
CREATE TABLE roles (
    role_id BIGSERIAL PRIMARY KEY,
    server_id UUID NOT NULL,
    name VARCHAR(30) NOT NULL,
    color VARCHAR(7) NOT NULL,
    -- INTEGER y no SMALLINT: la entidad mapea position como int, y ddl-auto=validate
    -- rechaza la diferencia entre smallint e integer.
    position INTEGER NOT NULL DEFAULT 0,
    created_by VARCHAR(22) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(22),
    updated_at TIMESTAMP,
    deleted_by VARCHAR(22),
    deleted_at TIMESTAMP,

    CONSTRAINT fk_roles_server
    FOREIGN KEY (server_id)
    REFERENCES servers(server_id),

    CONSTRAINT chk_roles_name
    CHECK (char_length(btrim(name)) BETWEEN 1 AND 30),
    CONSTRAINT chk_roles_color
    CHECK (color ~ '^#[0-9A-Fa-f]{6}$'),
    CONSTRAINT chk_roles_created_by
    CHECK (char_length(created_by) BETWEEN 3 AND 22 AND created_by = lower(btrim(created_by))),
    CONSTRAINT chk_roles_updated_by
    CHECK (char_length(updated_by) BETWEEN 3 AND 22 AND updated_by = lower(btrim(updated_by))),
    CONSTRAINT chk_roles_deleted_by
    CHECK (deleted_by IS NULL OR (char_length(deleted_by) BETWEEN 3 AND 22 AND deleted_by = lower(btrim(deleted_by))))
);

CREATE UNIQUE INDEX roles_server_name_unique_idx
    ON roles (server_id, LOWER(name))
    WHERE deleted_at IS NULL;

-- server_id forma parte de la clave y de la FK porque server_members se
-- identifica por (server_id, username): sin el no se puede garantizar que el
-- miembro y el rol pertenezcan al mismo servidor.
CREATE TABLE members_roles (
    server_id UUID NOT NULL,
    member_username VARCHAR(22) NOT NULL,
    role_id BIGINT NOT NULL,
    created_by VARCHAR(22) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(22),
    updated_at TIMESTAMP,
    deleted_by VARCHAR(22),
    deleted_at TIMESTAMP,

    PRIMARY KEY (server_id, member_username, role_id),

    CONSTRAINT fk_members_roles_member
    FOREIGN KEY (server_id, member_username)
    REFERENCES server_members(server_id, username),

    CONSTRAINT fk_members_roles_role
    FOREIGN KEY (role_id)
    REFERENCES roles(role_id),

    CONSTRAINT chk_members_roles_member_username
    CHECK (char_length(member_username) BETWEEN 3 AND 22 AND member_username = lower(btrim(member_username))),
    CONSTRAINT chk_members_roles_created_by
    CHECK (char_length(created_by) BETWEEN 3 AND 22 AND created_by = lower(btrim(created_by))),
    CONSTRAINT chk_members_roles_updated_by
    CHECK (char_length(updated_by) BETWEEN 3 AND 22 AND updated_by = lower(btrim(updated_by))),
    CONSTRAINT chk_members_roles_deleted_by
    CHECK (deleted_by IS NULL OR (char_length(deleted_by) BETWEEN 3 AND 22 AND deleted_by = lower(btrim(deleted_by))))
);

CREATE INDEX idx_members_roles_role
    ON members_roles (server_id, role_id);

-- Backfill del rol @everyone para servidores existentes.
-- Crea el rol @everyone en cada servidor y se lo asigna a todos los miembros actuales.

BEGIN;

-- 1. Crear rol @everyone para cada servidor que no lo tenga
INSERT INTO roles (server_id, name, color, position, created_by, created_at, updated_by, updated_at)
SELECT
    s.server_id,
    '@everyone',
    '#99AAB5',
    0,
    s.owner_username,
    s.created_at,
    s.owner_username,
    s.created_at
FROM servers s
WHERE NOT EXISTS (
    SELECT 1 FROM roles r
    WHERE r.server_id = s.server_id
      AND r.name = '@everyone'
      AND r.deleted_at IS NULL
);

-- 2. Asignar rol @everyone a todos los miembros de cada servidor
--    (solo donde no exista ya la asignación)
INSERT INTO members_roles (server_id, member_username, role_id, created_by, created_at, updated_by, updated_at)
SELECT
    sm.server_id,
    sm.username,
    r.role_id,
    sm.username,
    sm.joined_at,
    sm.username,
    sm.joined_at
FROM server_members sm
         JOIN roles r
              ON r.server_id = sm.server_id
                  AND r.name = '@everyone'
                  AND r.deleted_at IS NULL
WHERE NOT EXISTS (
    SELECT 1 FROM members_roles mr
    WHERE mr.server_id = sm.server_id
      AND mr.member_username = sm.username
      AND mr.role_id = r.role_id
      AND mr.deleted_at IS NULL
);

COMMIT;