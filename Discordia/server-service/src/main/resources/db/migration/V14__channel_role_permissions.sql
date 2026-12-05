-- Sobrescritura de permisos de un rol en un canal específico.
-- Esta tabla permite definir excepciones de permisos para un rol en un canal particular
-- sin afectar los permisos generales del rol en el resto del servidor.
-- Se sigue el patron de auditoria de permissions_roles: created_by/created_at NOT NULL,
-- deleted_by nullable y borrado logico con deleted_at. Como la sobrescritura dada de
-- baja sigue ocupando su clave primaria, reasignar un permiso previamente quitado
-- reactiva la fila en lugar de insertar otra.
CREATE TABLE channel_role_permissions (
    channel_id UUID NOT NULL,
    role_id BIGINT NOT NULL,
    permission_code VARCHAR(40) NOT NULL,
    created_by VARCHAR(22) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_by VARCHAR(22),
    updated_at TIMESTAMP,
    deleted_by VARCHAR(22),
    deleted_at TIMESTAMP,

    PRIMARY KEY (channel_id, role_id, permission_code),

    CONSTRAINT fk_channel_role_permissions_channel
    FOREIGN KEY (channel_id)
    REFERENCES channels(channel_id),

    CONSTRAINT fk_channel_role_permissions_role
    FOREIGN KEY (role_id)
    REFERENCES roles(role_id),

    CONSTRAINT fk_channel_role_permissions_permission
    FOREIGN KEY (permission_code)
    REFERENCES permissions(code),

    CONSTRAINT chk_channel_role_permissions_created_by
    CHECK (char_length(created_by) BETWEEN 3 AND 22 AND created_by = lower(btrim(created_by))),
    CONSTRAINT chk_channel_role_permissions_updated_by
    CHECK (updated_by IS NULL OR (char_length(updated_by) BETWEEN 3 AND 22 AND updated_by = lower(btrim(updated_by)))),
    CONSTRAINT chk_channel_role_permissions_deleted_by
    CHECK (deleted_by IS NULL OR (char_length(deleted_by) BETWEEN 3 AND 22 AND deleted_by = lower(btrim(deleted_by))))
);

CREATE INDEX idx_channel_role_permissions_channel
    ON channel_role_permissions (channel_id)
    WHERE deleted_at IS NULL;

CREATE INDEX idx_channel_role_permissions_role
    ON channel_role_permissions (role_id)
    WHERE deleted_at IS NULL;
