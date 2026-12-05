# Consumo de `server.authorization.changed.v1`

Messaging consume los avisos de cambio de autorización para invalidar su caché. El evento **no
decide permisos**: la autorización sigue resolviéndose por HTTP contra Server Service.

## Topología

| Elemento | Valor |
|---|---|
| Exchange | `server.events` (topic, durable) |
| Routing key | `server.authorization.changed.v1` |
| Cola | `messaging.authorization.changed.v1` (durable, compartida por las réplicas) |
| Header AMQP `event_type` | `ServerAuthorizationChanged.v1` |

La cola se declara solo si `CHANNEL_ACCESS_CACHE_ENABLED` está activo. Al ser compartida, una
sola réplica procesa cada aviso; la invalidación se aplica en el Redis compartido.

## Payload

```json
{
  "eventId": "9c2e0f34-...",
  "type": "server.authorization.changed",
  "version": 1,
  "occurredAt": "2026-11-11T12:00:00Z",
  "serverId": "7c1b2a3d-...",
  "channelIds": ["3f8a9f0e-..."],
  "usernames": ["lucia"],
  "reason": "role_assigned"
}
```

El contrato Pydantic está en
[`authorization_events_contract.py`](../../src/app/adapter/messaging/authorization_events_contract.py).
Rechaza tipos desconocidos, versiones distintas de 1, campos extra, usuarios con formato inválido
y listas con duplicados.

## Procesamiento

1. Deserializa y valida el contrato.
2. Si la caché está deshabilitada, hace `ack` y no hace nada.
3. Por cada `channelId`, incrementa `messaging:auth:revision:channel:{id}`.
4. Por cada `username`, incrementa `messaging:auth:revision:user:{username}`.
5. Hace `ack`.

Las entradas guardadas usan esas revisiones: si el evento llega después de una consulta y antes
de guardar la entrada, la entrada queda con una revisión vieja y se descarta en la próxima
lectura. Un evento duplicado solo invalida dos veces y es inocuo.

## Fallos

- Contrato inválido: se registra y se hace `ack`.
- Redis caído o error al invalidar: se registra y se hace `ack`. El TTL de la caché acota la
  inconsistencia; no se reencola para no generar un bucle de reintentos.
- Caché deshabilitada: se hace `ack` sin invalidar. La caché no se usa en ese modo.

## Relación con `channel.deleted.v1`

`channel.deleted.v1` se sigue consumiendo en la cola existente
`messaging.channel.deleted.v1`. Antes de purgar los mensajes, ese consumidor invalida la
autorización cacheada del canal. Así un canal borrado no puede aceptar envíos durante el TTL.
