# Consulta de lectores de canal por AMQP

El consumidor está habilitado por defecto. Para desactivarlo en SS, usar
`CHANNEL_READERS_ENABLED=false`.
El flujo usa los exchanges topic existentes y una cola compartida por las réplicas de SS.

| Mensaje | Exchange | Routing key |
| --- | --- | --- |
| Solicitud de NS | `request-to.server` | `server.channel.readers.v1` |
| Respuesta de SS a NS | `server.events` | `server.channel.readers-response.notifications.v1` |
| Invalidación existente de SS | `server.events` | `server.authorization.changed.v1` |

`CHANNEL_READERS_QUEUE` define el nombre de la cola de solicitud y vale
`server.channel.readers.v1` por defecto. Los nombres de exchange respetan la
configuración de membresías y eventos de SS. NS debe enlazar la clave exacta de
respuesta en su cola de servidores antes de enviar consultas. Los permisos AMQP
controlan qué servicios pueden publicar. `source` identifica al servicio.

## Solicitud v1

```json
{
  "eventId": "95c35311-6783-4701-aab4-890eb70aac49",
  "source": "notifications",
  "type": "channel-readers-request",
  "version": 1,
  "payload": {
    "serverId": "dc8d7b77-c006-4b50-b158-c886b3c15bdb",
    "channelId": "60bf82d7-3a43-49e6-8638-420f94151c07",
    "cursor": null
  }
}
```

Omitir `cursor` o enviar `null` para empezar. Para continuar, copiar el cursor
exacto de la última respuesta y generar un nuevo `eventId`.

## Respuesta v1

El envelope lleva un nuevo `eventId`, `source: server`,
`type: channel-readers-response`, `version: 1` y `correlationId` igual al
`eventId` solicitado. También se envía la propiedad AMQP `correlationId`.
El payload contiene `serverId`, `channelId` y `status`.

- `resolved` incluye `usernames`, con hasta 100 lectores, y `nextCursor`.
  SS examina hasta 100 miembros por página y aplica permisos efectivos, incluidos
  los overrides del canal. Una página vacía puede tener cursor. Solo
  `nextCursor: null` marca el final. Cada página refleja el estado de SS al resolverla.
- `not_found` indica que el servidor o el canal de texto activo no está disponible
  para ese par de IDs.
- `failed` indica un error al consultar SS.

Las solicitudes inválidas se descartan. La respuesta es best effort y se publica
sin persistencia ni reintentos del consumidor. Si vence la espera de NS o alguna
página falla, NS descarta el resultado parcial. Las páginas pueden cambiar entre
solicitudes. NS puede usar su generación de caché para descartar consultas que
coincidan con una invalidación.

La consulta existente [de servidores por usuario](server-membership.md) sigue
disponible para reconciliar bindings. Para invalidación, NS puede reutilizar
[el evento de autorización](authorization-events.md), que incluye las expulsiones. Para borrar la entrada de un canal eliminado, consumir también el evento existente [channel.deleted.v1](../CHANNEL-DELETED-EVENT.md).

## Prueba de integración

Configurar "SS_TEST_LAVINMQ_URL" con la URL AMQP de un broker aislado y ejecutar

    ./mvnw -Dtest=ChannelReadersAmqpIntegrationTest test

La prueba publica una solicitud por LavinMQ y verifica la respuesta correlacionada.
