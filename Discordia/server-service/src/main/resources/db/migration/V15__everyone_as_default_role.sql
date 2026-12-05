-- El rol base (@everyone) es el rol por defecto de todo servidor: lo recibe cada miembro al
-- entrar, asi que servers.default_role_id no puede quedar en null. Se rellenan los que quedaron
-- vacios (servidores creados antes de que existiera la columna, o con el rol extra desasignado).
--
-- La columna sigue siendo nullable porque el servidor se inserta antes de que exista su rol base
-- (roles.server_id referencia a servers), y en esa transaccion todavia no hay rol al que apuntar.
-- La garantia la sostienen la creacion y la actualizacion del servidor.
--
-- Un servidor sin rol base vigente se deja como estaba: no se inventa un rol desde la migracion.
-- El rol base no se puede borrar ni dar de baja desde la aplicacion, asi que solo deberian
-- afectarse datos de servidores previos a V6.
UPDATE servers s
SET default_role_id = r.role_id,
    updated_by = s.owner_username,
    updated_at = CURRENT_TIMESTAMP
FROM roles r
WHERE s.default_role_id IS NULL
  AND r.server_id = s.server_id
  AND r.name = '@everyone'
  AND r.position = 0
  AND r.deleted_at IS NULL;
