-- HU 48: permiso específico para reaccionar a mensajes.
INSERT INTO permissions (code) VALUES ('add_reactions');

-- Conserva el acceso actual: todo rol que podía enviar mensajes también puede
-- reaccionar. Después los administradores pueden revocarlo globalmente o por canal.
INSERT INTO permissions_roles (
    role_id,
    permission_code,
    created_by,
    created_at,
    updated_by,
    updated_at
)
SELECT
    role_id,
    'add_reactions',
    created_by,
    created_at,
    updated_by,
    updated_at
FROM permissions_roles
WHERE permission_code = 'send_messages'
  AND deleted_at IS NULL;

-- Las sobrescrituras son un set completo. Si un rol podía escribir en un canal
-- concreto, conserva también la posibilidad de reaccionar allí.
INSERT INTO channel_role_permissions (
    channel_id,
    role_id,
    permission_code,
    created_by,
    created_at,
    updated_by,
    updated_at
)
SELECT
    channel_id,
    role_id,
    'add_reactions',
    created_by,
    created_at,
    updated_by,
    updated_at
FROM channel_role_permissions
WHERE permission_code = 'send_messages'
  AND deleted_at IS NULL;
