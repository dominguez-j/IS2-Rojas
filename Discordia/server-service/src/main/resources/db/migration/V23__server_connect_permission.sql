-- Permiso de voz: habilita conectarse a un canal de voz del servidor.
-- Voice Service lo exige por canal con la misma autorizacion interna que usa
-- Messaging para autorizar el envio de mensajes, asi que el silencio temporal
-- tambien lo revoca. @everyone arranca con connect: todos pueden entrar a voz
-- salvo que un override o un silencio se lo saque.

INSERT INTO permissions (code)
VALUES ('connect');

-- Backfill de los servidores existentes, idempotente: el @everyone de cada uno
-- queda con el mismo set que el dominio ya otorga a los nuevos (ver
-- Role.EVERYONE_DEFAULT_PERMISSIONS).
INSERT INTO permissions_roles (role_id, permission_code, created_by, created_at)
SELECT r.role_id, 'connect', r.created_by, now()
FROM roles r
WHERE r.deleted_at IS NULL
  AND r.name = '@everyone'
  AND r.position = 0
  AND NOT EXISTS (
    SELECT 1 FROM permissions_roles pr
    WHERE pr.role_id = r.role_id AND pr.permission_code = 'connect'
  );
