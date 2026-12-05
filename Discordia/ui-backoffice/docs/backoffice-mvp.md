# Backoffice MVP

## Objetivo

Entregar el cliente web obligatorio para que el staff global de Discordia pueda administrar cuentas y consultar servidores de la plataforma.

El rol `STAFF` es global y no se relaciona con los roles configurables dentro de cada servidor.

## Flujos incluidos

1. Ingreso con credenciales de Discordia y rechazo de usuarios sin rol `STAFF`.
2. Listado paginado de usuarios.
3. Búsqueda de usuarios por username o email.
4. Filtro de usuarios por estado activo o suspendido.
5. Suspensión y reactivación de cuentas con confirmación.
6. Listado paginado de servidores con propietario, cantidad de miembros y fecha de creación.
7. Búsqueda de servidores por nombre.
8. Cierre de sesión y manejo de sesión vencida.
9. Eliminación permanente de servidores con confirmación explícita.
10. Expediente consolidado de usuario con cuenta, membresías, actividad, reportes y acciones.
11. Expediente consolidado de servidor con datos, actividad, reportes y acciones.

## Fuera del MVP

- Suspensión de servidores.
- Reportes, métricas e incidentes.
- Edición de usuarios o servidores.
- Administración de roles de staff desde la interfaz.

## Mapa de pantallas

```text
/login
  └── autenticación de staff

/
  └── redirección a /users

/users
  ├── búsqueda y filtro
  ├── listado paginado
  ├── suspender / reactivar
  └── /users/:username/investigation

/servers
  ├── búsqueda
  ├── listado paginado
  ├── eliminación permanente con confirmación
  └── /servers/:serverId/investigation
```

## Contratos integrados

```text
POST   /auth/login
POST   /auth/refresh
POST   /auth/logout
GET    /api/v1/admin/users?query=&status=&page=&size=
GET    /api/v1/admin/users/{username}
POST   /api/v1/admin/users/{username}/suspension
GET    /api/v1/admin/servers/{serverId}/investigation
GET    /api/v1/admin/servers/investigations/users/{username}
GET    /api/v1/admin/messages/activity?username=|channelId=
DELETE /api/v1/admin/users/{username}/suspension
GET    /api/v1/admin/servers?query=&page=&size=
DELETE /api/v1/admin/servers/{serverId}
```

Las operaciones bajo `/api/v1/admin/**` requieren el rol global `STAFF` en backend. La protección visual del frontend no reemplaza esa autorización.

## Estados de interfaz obligatorios

- Cargando.
- Resultado vacío.
- Error recuperable con opción de reintento.
- Sesión vencida.
- Acceso denegado.
- Confirmación antes de suspender o reactivar.
- Resultado exitoso o fallido de cada acción.
