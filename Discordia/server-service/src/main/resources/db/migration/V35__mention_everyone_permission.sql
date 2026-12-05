-- Permiso para mencionar a todo el servidor con @everyone.
-- No se agrega a los permisos fijos de @everyone ni a los defaults de roles nuevos:
-- el propietario y quien tenga administrator lo obtienen por jerarquía, y el resto
-- solo si un rol se lo concede explícitamente.
INSERT INTO permissions (code)
VALUES ('mention_everyone');
