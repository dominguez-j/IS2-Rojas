-- Permisos fijos de @everyone: ver canales y enviar mensajes.
-- Inserta los que falten y reactiva los que estuvieran dados de baja, porque
-- permissions_roles tiene borrado lógico y la PK (role_id, permission_code) sigue
-- ocupada aunque deleted_at no sea NULL.
INSERT INTO permissions_roles (role_id, permission_code, created_by, created_at, updated_by, updated_at)
SELECT
    r.role_id,
    p.code,
    r.created_by,
    r.created_at,
    r.created_by,
    r.created_at
FROM roles r
CROSS JOIN (VALUES ('view_channels'), ('send_messages')) AS p(code)
WHERE r.name = '@everyone'
  AND r.position = 0
  AND r.deleted_at IS NULL
ON CONFLICT (role_id, permission_code)
DO UPDATE SET deleted_at = NULL,
              deleted_by = NULL,
              updated_by = EXCLUDED.updated_by,
              updated_at = EXCLUDED.updated_at;

-- Cualquier otro permiso que tuviera @everyone queda revocado: su set es fijo.
UPDATE permissions_roles pr
SET deleted_at = CURRENT_TIMESTAMP,
    deleted_by = r.created_by,
    updated_by = r.created_by,
    updated_at = CURRENT_TIMESTAMP
FROM roles r
WHERE pr.role_id = r.role_id
  AND r.name = '@everyone'
  AND r.position = 0
  AND r.deleted_at IS NULL
  AND pr.deleted_at IS NULL
  AND pr.permission_code NOT IN ('view_channels', 'send_messages');
