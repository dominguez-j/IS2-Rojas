# API asíncrona de users-service

[asyncapi.json](asyncapi.json) es el contrato de mensajería en
[AsyncAPI 3.0](https://www.asyncapi.com/docs/reference/specification/v3.0.0),
con [bindings AMQP 0-9-1](https://www.asyncapi.com/docs/reference/bindings/amqp).
Es un documento mantenido junto al código; no se genera automáticamente desde
anotaciones Java. No requiere dependencias nuevas ni un endpoint del servicio.

## Cómo leerlo

Las operaciones se describen desde users-service: `receive` significa que este
servicio consume; `send` significa que publica. Los destinos son los defaults
actuales. Los overrides de entorno están en `x-runtime-configuration` y
[CONFIGURATION_VAULTS.md](../CONFIGURATION_VAULTS.md).

| Dirección | Mensaje | Exchange | Routing key | Cola propia de User |
|---|---|---|---|---|
| Recibe | `AvatarValidationCompleted.v1` | `avatar.events` | `avatar.validated.v1` | `users.avatar.validation.v1` |
| Recibe | `AvatarThumbnailCompleted.v1` | `avatar.events` | `avatar.thumbnail.completed.v1` | `users.avatar.thumbnail.v1` |
| Recibe | `AvatarObjectsDeletionCompleted.v2` | `avatar.events` | `avatar.deleted.v2` | `users.avatar.deletion.v2` |
| Publica | `ThumbnailUpdated.v1` | `users.events` | `users.profile.thumbnail-updated.v1` | La declara Messaging |
| Publica | `PresenceStateChanged.v1` | `users.events` | `users.presence.state-changed.v1` | La declara Messaging |
| Publica | `AvatarObjectsDeletionRequested.v3` | `avatar.commands` | `avatar.delete.v3` | La declara el servicio de imágenes |
| Publica | `PasswordRecoveryEmailRequested.v1` | `notifications.commands` | `email.send.v1` | La declara el consumidor |
| Publica | `UserPasswordChanged.v2` | `notifications.commands` | `auth.sessions.revoke.v2` | La declara el consumidor |
| Publica | `UserSuspended.v1` | `notifications.commands` | `auth.sessions.revoke.v2` | La declara el consumidor |

Cada mensaje incluye su schema y ejemplos ficticios. Validación tiene ejemplos
aprobado y rechazado, y miniatura tiene ejemplos `AVAILABLE` y `FAILED`. Las bajas y sus confirmaciones identifican la familia por
`upload_id`, sin referencias físicas de GCS; las restricciones que dependen de datos persistidos,
como comprobar la identidad de la baja o el número de solicitud, se explican en las
descripciones y extensiones, no se simulan mediante un schema estático.

Los publicadores de outbox escriben el tipo de evento en el header AMQP `event_type` y su
identificador en la propiedad AMQP `messageId`. Los mensajes de avatar además
incluyen `event_type` en el JSON; los tres mensajes de notificaciones/revocación
no lo incluyen. Recuperación usa `message_id` en el JSON, mientras los demás
mensajes salientes usan `event_id`. No son envelopes uniformes.

Los canales entrantes describen la cola consumida. Su extensión `x-routing`
indica exchange, binding y DLQ. Los salientes describen routing key y exchange:
User no define las colas de otros servicios. Las DLQ reciben el mensaje original
fallido; no constituyen otro evento de negocio ni tienen un consumidor implementado
por User.

## Garantías y alcance

La explicación sencilla de inbox/outbox está en [AVATAR_FLOW.md](../AVATAR_FLOW.md).
El contrato detallado de avatar y la confirmación esperada del servicio de imágenes están en
[AVATAR_EVENTS.md](../AVATAR_EVENTS.md).

Las solicitudes de baja y los mensajes de notificaciones y revocación pasan por outbox y
pueden repetirse. El aviso de miniatura se publica después del commit, sin outbox ni
respuesta de Messaging. `USER_EVENTS_EXCHANGE` configura el exchange, con valor
predeterminado `users.events`. El aviso usa `eventId` en el JSON y `messageId` en AMQP. Los listeners de avatar
guardan cambios e inbox antes de confirmar consumo. No hay entrega exactamente
una vez. El archivo documenta el lado implementado por User; no verifica que el servicio de imágenes,
Notifications u otros consumidores estén desplegados o conectados.

Para baja, una retransmisión técnica conserva `event_id` y payload. Un ciclo
nuevo conserva `deletion_id` y alcance, aumenta `request_no` y obtiene otro
`event_id`. User espera por defecto 24 horas desde el más tardío entre
`not_before` y publicación, y revisa cada minuto hasta recibir finalización.
`not_before` es una fecha absoluta, no un contador reiniciado al recibir.

## Visualizar y validar

Abrir [AsyncAPI Studio](https://studio.asyncapi.com/) e importar `asyncapi.json`
para navegar los canales, operaciones, schemas y ejemplos.

Si se dispone de la [CLI oficial](https://www.asyncapi.com/docs/tools/cli),
desde la raíz del repositorio:

```bash
asyncapi validate docs/asyncapi/asyncapi.json
```

Actualizar este documento y el contrato cuando cambien payloads, tipos de evento,
destinos o garantías. Revisar conjuntamente el productor y su consumidor. Los
ejemplos no contienen credenciales ni tokens utilizables. El host del broker es
ilustrativo y no reemplaza `RABBITMQ_URL`.


## Aviso de refresco de TN

`ThumbnailUpdated.v1` conserva exchange, routing key, envelope y garantias. Su payload
nuevo es `{ "username": "mateo", "uploadId": "9c7a6b5d-4936-4a28-9e39-0519a6d2b42a" }`.
User incluye el ID tanto al recibir la TN de un avatar aprobado como al aprobar un
avatar cuya TN ya existe. Se captura en la transaccion y se publica despues del commit.
Messaging debe aceptar primero el campo y mantener compatibilidad con avisos anteriores
sin ID; desplegar consumidores antes de habilitar el productor actualizado.

El ID identifica el intento de carga, no una revision de TN ni de recorte y no permite
construir una URL de descarga. El cliente consulta el endpoint de TN para obtener la
URL autorizada vigente y su recorte. No se agregan URLs firmadas, coordenadas, referencias
GCS ni datos del perfil al evento. Un aviso atrasado no obliga a restaurar esa carga:
prevalece la respuesta actual del endpoint.
