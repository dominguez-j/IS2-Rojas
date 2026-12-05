# Evento `server.authorization.changed.v1`

Server Service publica este evento cuando cambia algo que puede alterar la autorización de un
usuario sobre un canal. Messaging Service lo consume solo para invalidar su caché de
autorizaciones; **la decisión de permisos sigue siendo la consulta HTTP interna**.

## Topología

| Elemento | Valor |
|---|---|
| Exchange | `server.events` (topic, durable) |
| Routing key | `server.authorization.changed.v1` |
| Header AMQP `event_type` | `ServerAuthorizationChanged.v1` |
| `messageId` AMQP | `eventId` |
| Consumidor | Cola durable `messaging.authorization.changed.v1` de Messaging Service |

## Payload

```json
{
  "eventId": "9c2e0f34-...",
  "type": "server.authorization.changed",
  "version": 1,
  "occurredAt": "2026-11-11T12:00:00Z",
  "serverId": "7c1b2a3d-...",
  "channelIds": ["3f8a9f0e-..."],
  "usernames": [],
  "reason": "role_updated"
}
```

- `serverId`: servidor donde ocurrió el cambio.
- `channelIds`: canales cuyas entradas cacheadas quedan afectadas.
- `usernames`: usuarios cuyas entradas cacheadas quedan afectadas.
- `reason`: motivo informativo (`role_updated`, `role_deleted`, `role_assigned`,
  `role_removed`, `member_joined`, `member_left`, `member_kicked`, `member_banned`,
  `member_unbanned`, `member_muted`, `member_unmuted`,
  `channel_permissions_overridden`, `blocked_words_updated`, `ownership_transferred`).

Las listas pueden ser vacías. El emisor calcula el conjunto mínimo: un cambio de rol o de
palabras bloqueadas lista todos los canales del servidor; un cambio de membresía o rol asignado
lista el usuario; un cambio de override lista el canal.

## Emisión y garantías

- El evento se escribe en `outbox_events` dentro de la misma transacción que la mutación.
- `OutboxPublisher` lo publica después del commit, con publisher confirms y reintentos.
- La entrega es at-least-once. Un duplicado solo invalida dos veces; es inocuo.
- Si el evento se pierde, el TTL de la caché de Messaging acota la inconsistencia.
- No se publica en lecturas ni en operaciones que no cambian permisos.

## Puntos de emisión

| Cambio | Archivo |
|---|---|
| Actualizar o borrar rol | `UpdateRoleService`, `DeleteRoleService` |
| Asignar o quitar rol | `AssignRoleToMemberService`, `RemoveRoleFromMemberService` |
| Unirse, salir, expulsar, banear o desbanear | `JoinServerByInvitationService`, `LeaveServerService`, `KickMemberService`, `BanMemberService` |
| Silenciar o levantar silencio | `MuteMemberService`, `UnmuteMemberService` |
| Override de permisos de canal | `OverrideChannelRolePermissionsService` |
| Palabras bloqueadas | `UpdateBlockedWordsService` |
| Transferencia de propiedad | `RespondOwnershipTransferService` |
| Borrado de canal o servidor | Evento existente `channel.deleted.v1` |

## Configuración

| Variable | Valor predeterminado | Uso |
|---|---|---|
| `SERVER_EVENTS_EXCHANGE` | `server.events` | Exchange de eventos de dominio. |
| `SERVER_AUTHORIZATION_CHANGED_ROUTING_KEY` | `server.authorization.changed.v1` | Clave de publicación. |

El evento no reemplaza la autorización síncrona. Messaging lo usa para invalidar y, si no llega,
el TTL de la caché es la red de seguridad.
