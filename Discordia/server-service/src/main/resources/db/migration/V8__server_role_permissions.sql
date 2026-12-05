-- Permisos locales: catalogo de permisos y su asignacion a roles.
-- `permissions` es un catalogo fijo que mantiene el enum Permission del dominio:
-- cada fila existe porque permissions_roles tiene una FK hacia ella, de modo que
-- una asignacion no puede apuntar a un codigo inexistente.
-- Se sigue el patron de auditoria de members_roles: created_by/created_at NOT NULL,
-- deleted_by nullable y borrado logico con deleted_at. Como la asignacion dada de
-- baja sigue ocupando su clave primaria, reasignar un permiso previamente quitado
-- reactiva la fila en lugar de insertar otra.
CREATE TABLE permissions (
    code VARCHAR(40) PRIMARY KEY
);

INSERT INTO permissions (code) VALUES
    ('view_channels'),
    ('send_messages'),
    ('manage_messages'),
    ('manage_channels'),
    ('manage_roles'),
    ('kick_members'),
    ('ban_members'),
    ('administrator');

CREATE TABLE permissions_roles (
    role_id BIGINT NOT NULL,
    permission_code VARCHAR(40) NOT NULL,
    created_by VARCHAR(22) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(22),
    updated_at TIMESTAMP,
    deleted_by VARCHAR(22),
    deleted_at TIMESTAMP,

    PRIMARY KEY (role_id, permission_code),

    CONSTRAINT fk_permissions_roles_role
    FOREIGN KEY (role_id)
    REFERENCES roles(role_id),

    CONSTRAINT fk_permissions_roles_permission
    FOREIGN KEY (permission_code)
    REFERENCES permissions(code),

    CONSTRAINT chk_permissions_roles_created_by
    CHECK (char_length(created_by) BETWEEN 3 AND 22 AND created_by = lower(btrim(created_by))),
    CONSTRAINT chk_permissions_roles_updated_by
    CHECK (updated_by IS NULL OR (char_length(updated_by) BETWEEN 3 AND 22 AND updated_by = lower(btrim(updated_by)))),
    CONSTRAINT chk_permissions_roles_deleted_by
    CHECK (deleted_by IS NULL OR (char_length(deleted_by) BETWEEN 3 AND 22 AND deleted_by = lower(btrim(deleted_by))))
);

CREATE INDEX idx_permissions_roles_role
    ON permissions_roles (role_id)
    WHERE deleted_at IS NULL;
