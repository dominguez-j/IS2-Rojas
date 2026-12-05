# ADR 0002 — Autorización interna de avisos por servidor

## Estado

Aceptado para la primera integración con Messaging.

## Decisión

Messaging consulta `GET /internal/servers/{serverId}/watch-authorization?username=<username>`
antes de registrar el interés de un socket. La ruta exige `Authorization: Internal <credencial>`.
Messaging obtiene el username de la sesión autenticada.

| Estado | Resultado |
|---|---|
| `204` | El servidor está activo y el usuario es propietario o miembro actual. |
| `400` | Falta `username`. |
| `401` | La credencial interna está ausente o es inválida. |
| `403` | El usuario no pertenece al servidor. |
| `404` | El servidor no existe o fue eliminado. |
| `422` | El identificador o el username tienen formato inválido. |

La autorización cubre avisos del servidor. Los permisos de canal se comprueban en su
flujo correspondiente. Un miembro puede observar avisos de un servidor aunque no tenga
canales de texto visibles.

## Motivo

El alta requiere una decisión vigente antes de registrar la suscripción. La consulta
HTTP interna reutiliza la autenticación entre servicios y consulta la membresía en su
fuente de verdad. Su costo se paga al cambiar el servidor observado. Si falla la
consulta, Messaging no debe dar de alta la suscripción. Una futura solicitud por el
broker deberá conservar esa condición antes de confirmar el alta.
