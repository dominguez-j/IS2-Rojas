# Username como identidad de usuario

## Decisión

La cuenta pertenece a users-service y se referencia exclusivamente por su username
normalizado. Gateway emite ese valor en `sub`; Server valida firma, emisor,
vigencia y que el subject sea canónico (3 a 22 caracteres, sin NUL, sin espacios
externos y normalizado a minúsculas). Un subject UUID antiguo obtiene 401.
No se usa el claim redundante `username` como alternativa al subject.

Se conserva la arquitectura hexagonal documentada en [ARCHITECTURE.md](../ARCHITECTURE.md)
y la organización existente: controller -> application service -> command/usecase
-> dominio/puertos -> adaptadores JPA. No se añaden usecases, endpoints, dependencias
ni consultas remotas para traducir identidades. `Username` es un objeto de valor
local que valida la referencia; no reproduce la gestión de cuentas de User.
Los contratos existentes usan strings canónicos para esas referencias.

## Alcance y contrato incompatible

- Propietario: `ownerUsername` en dominio y respuesta HTTP; `owner_username` en SQL.
- Miembro: `username` en comando, dominio y respuesta HTTP; PK `(server_id, username)`.
- Auditoría: `createdBy`, `updatedBy`, `deletedBy` conservan sus nombres, con usernames
  en vez de UUID, en servidores, canales e invitaciones.
- Consultas de membresía: `findByUsername`, `findByServerIdAndUsername` y variantes.
- El actor se obtiene del principal autenticado. No se generan UUID aleatorios ni
  se inventa un usuario `system` cuando falta identidad.
- `serverId`, `channelId`, `categoryId` e `invitationId` siguen siendo UUID.

Las rutas no cambian. Los consumidores de las respuestas deben reemplazar `ownerId`
por `ownerUsername` y `userId` por `username`. Debe coordinarse el despliegue con
Gateway y User, y renovar tokens cuyo subject todavía sea UUID.
Los permisos de propietario y la prohibición de abandonar un servidor propio se
siguen comprobando, ahora por username. No se modifican reglas de permisos de
canales que ya estaban pendientes en la implementación.

## Migraciones efectivas

`V3__reference_users_by_username.sql` ya fue aplicada en producción y no debe
modificarse. Esa migración vacía `servers` y las tablas dependientes mediante
`TRUNCATE ... CASCADE`, reemplaza `servers.owner_id` por `owner_username` y deja
pendiente el resto de las referencias.

`V4__complete_username_references.sql` completa el esquema que espera la aplicación:
convierte la auditoría de servidores, canales e invitaciones a `VARCHAR(22)`, renombra
`server_members.user_id` a `username`, conserva su clave primaria y renombra el índice.
También agrega restricciones para aceptar únicamente usernames canónicos. V4 no vuelve
a borrar datos ni cambia columnas que no representen identidades de usuario.

En un entorno que ya ejecutó V3, restaurar información histórica requiere un backup
externo; desplegar V4 sólo recupera la compatibilidad del esquema con la aplicación.

## Verificación

Ejecutar `./mvnw clean verify` (unitarios, HTTP, mappers, JaCoCo >=70% y Spotless).
Los tests H2 crean el esquema JPA y no prueban los bloques PostgreSQL de Flyway;
las migraciones deben verificarse además sobre PostgreSQL.

Prueba reproducible: `bash src/test/scripts/test-username-migration.sh`, con Docker
disponible. Usa PostgreSQL 18 en un contenedor temporal sin puertos ni volúmenes;
ejecuta V1 a V4, comprueba tipos y nombres de columnas, PK/FK, índice de membresías,
inserciones con usernames y rechazo de identidades no canónicas.
No consulta la base real y elimina únicamente el contenedor de prueba al terminar.

Los ADR compartidos enlazados desde ARCHITECTURE.md no estuvieron accesibles durante
esta revisión. Se conserva la decisión local documentada y la propiedad de datos
sin introducir contratos nuevos entre servicios.
