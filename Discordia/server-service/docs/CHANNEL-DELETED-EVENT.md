# Evento `ChannelDeleted.v1`

Server Service publica este evento cuando se elimina un canal, para que Messaging
Service elimine físicamente los mensajes de ese canal. La baja del servidor usa el
mismo evento por cada canal activo antes de que el worker complete el borrado físico.

## Topología

| Elemento | Valor |
|---|---|
| Exchange | `server.events` (topic, durable; lo declara Server Service) |
| Routing key | `channel.deleted.v1` |
| Cola | `messaging.channel.deleted.v1` (durable; la declara Messaging Service) |
| Header AMQP `event_type` | `ChannelDeleted.v1` |
| `messageId` AMQP | `eventId` |

## Payload

```json
{
  "eventId": "9c2e0f34-...",
  "type": "channel.deleted",
  "channelId": "3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60",
  "serverId": "7c1b2a3d-...",
  "occurredAt": "2026-10-13T12:00:00.000Z",
  "deletedBy": "fede"
}
```

`serverId`, `occurredAt` y `deletedBy` son informativos. Messaging sólo exige
`eventId`, `type` y `channelId`.

## Emisión y garantías

- La fila se escribe en `outbox_events` dentro de la misma transacción que la marca
  lógica del canal o del servidor en estos flujos: `DELETE /api/v1/servers/channels/{id}`,
  `DELETE /api/v1/servers/{id}` (un evento por canal activo) y
  `DELETE /api/v1/admin/servers/{id}` (un evento por canal activo).
- El publicador programado envía con publisher confirms y reintenta hasta confirmar;
  la entrega es at-least-once.
- El consumer de Messaging hace `nack(requeue=True)` si el `DELETE` falla, así que la
  baja de mensajes no se pierde. La purga es idempotente: un evento repetido borra 0
  filas.
- Configuración: `RABBITMQ_URL`, `SERVER_EVENTS_EXCHANGE` (default `server.events`),
  `CHANNEL_DELETED_ROUTING_KEY` (default `channel.deleted.v1`) y
  `OUTBOX_POLL_INTERVAL_MS` vía `server-events.poll-interval-ms` (default 1000).

## Purga en Messaging

`PurgeChannelMessagesService` ejecuta:

```sql
DELETE FROM messages
WHERE scope_type = 'channel' AND scope_id = :channel_id;
```

No quedan tombstones para los mensajes del canal. La eliminación individual de un
mensaje sigue siendo lógica (`deleted_at`/`deleted_by`) para poder emitir el tombstone
en vivo; la baja masiva de un canal o servidor es física.
