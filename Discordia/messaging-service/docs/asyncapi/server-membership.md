# Consulta de membresías por AMQP

Estado: el transporte y procesamiento están implementados en Messaging y Server Service.
El frontend aún debe incorporar el manejo de `thumbnail-refresh`.

| Mensaje | Exchange de tipo topic | Clave de publicación y enlace |
|---|---|---|
| UserServersMembershipRequest | `request-to.server` | `server.membership.user-servers.v1` |
| UserServersMembershipResponse | `server.events` | `server.membership.user-servers-response.v1` |

Server Service consume solicitudes en una cola compartida entre sus réplicas, con nombre
predeterminado `server.membership.user-servers.v1`. Messaging consume respuestas en la
cola compartida `messaging.realtime.server.membership`. Los nombres de exchange son
valores predeterminados del contrato y se configuran por entorno.
SS enlaza la clave exacta de solicitud. MS enlaza `server.membership.*.v1`, siguiendo
el esquema de grupos, y admite únicamente el tipo de respuesta registrado.

El esquema legible por herramientas está en [server-membership.json](server-membership.json).

## Solicitud

El envelope contiene `eventId` (UUID de la solicitud), `source` (servicio solicitante),
`type: user-servers-membership-request`, `version: 1` y `payload`.
El payload contiene `username` canónico y un objeto `context` opcional.

El contexto puede transportar el identificador y el frame del aviso que originó la consulta.
Server Service lo devuelve sin interpretarlo. Messaging valida el tipo y los destinatarios
antes de usarlo. El campo `source` identifica al solicitante y no constituye autenticación.
Los permisos del broker controlarán quién puede publicar solicitudes y respuestas.

## Respuesta

Tiene un `eventId` nuevo, `source: server`, `type: user-servers-membership-response`,
`version: 1`, y `correlationId` igual al `eventId` de la solicitud.
El payload conserva el username y el contexto e incluye uno de estos resultados.

- `status: resolved` y `serverIds` con todos los servidores activos en los que el usuario
  es propietario o miembro actual. La lista contiene UUID únicos y puede estar vacía.
- `status: failed` y `errorCode: membership_lookup_failed`. En este resultado se omite
  `serverIds`, para distinguir un fallo de consulta de una resolución sin membresías.

Las respuestas describen el estado leído al resolver la solicitud. La primera versión devuelve
la lista completa. La consulta y la respuesta son descartables y pueden repetirse.
El aviso al propio usuario sigue su flujo inmediato. La publicación para servidores se
realiza cuando llega la respuesta, sin retener la solicitud en memoria ni en base de datos.

## Procesamiento en Messaging

1. El consumidor de `users.profile` valida el evento y transforma su payload en
   `thumbnail-refresh`. Intenta primero la publicación al dueño por `dm.user.<username>`.
2. El paso posterior del registro de thumbnail invoca `RequestServerNotificationAudience`.
   Este crea una solicitud con UUID propio y contexto `{eventId, frame}`: `eventId` es
   el UUID del evento de thumbnail original y `frame` es el frame público completo.
3. `RabbitServerMembershipRequestPublisher` publica en `SERVER_REQUESTS_EXCHANGE`,
   predeterminado `request-to.server`, con la clave de solicitud v1. La publicación es
   no persistente y usa `mandatory=False`; no espera una respuesta de SS. El fallo del
   aviso al dueño no impide intentar esta solicitud, ni el fallo de la solicitud revierte
   el aviso ya publicado.
4. El grupo `server.membership` consume la respuesta desde la cola compartida
   `messaging.realtime.server.membership`. Usa TTL de 30 segundos, prefetch 4 y la misma
   configuración de segmentación que los demás grupos de avisos.
5. Para `resolved`, valida el contexto con `ServerNotificationContext`: exige un UUID
   original, un frame conocido y que el username del frame coincida con el de la respuesta.
   No admite campos adicionales ni destinos indicados dentro del contexto. Los UUID de
   servidores salen exclusivamente de `serverIds`, que no puede contener duplicados.
6. Publica una copia por servidor mediante `AudiencePublisher.publish_to_server`,
   conservando el UUID original del aviso. El consumidor de audiencia de cada réplica
   comprueba la clave y entrega únicamente el frame público a sus sockets observadores.

Una respuesta `failed` no genera avisos. Una lista vacía no tiene destinatarios. Un contexto
inválido, un tipo desconocido o una versión incorrecta se registra y descarta con `ack`.
Un fallo de publicación a un servidor no impide intentar los restantes. No se consulta SS
por HTTP para resolver esta audiencia. No hay inbox, outbox ni correlaciones pendientes en
memoria: una réplica puede consumir la respuesta solicitada por otra. `correlationId`
permite relacionar mensajes, pero no prueba autenticidad; se confía en los permisos del
broker y en el productor SS. Este canal no se usa para decisiones de autorización.

## Configuración y extensión

`SERVER_REQUESTS_EXCHANGE` debe coincidir con `SERVER_MEMBERSHIP_REQUESTS_EXCHANGE` de SS.
`SERVER_EVENTS_EXCHANGE` debe coincidir en ambos servicios. Las claves son constantes v1.
El modo predeterminado consume ambos grupos. En modo segmentado, distribuir `users.profile`
y `server.membership` entre despliegues y asegurar al menos un consumidor por cada grupo.

`NotificationRegistration.followup` define un paso posterior opcional para eventos que
necesiten una audiencia asíncrona. El consumidor intenta primero todas las publicaciones
inmediatas y luego ese paso; sus fallos no reencolan el evento. Los demás eventos no
necesitan implementar un paso posterior. Para admitir otro frame en respuestas de SS,
ampliar `NotificationFrame`, su validación de relación con el usuario y el contrato de
contexto; un payload genérico no se reenvía directamente al WebSocket.


El `frame` opaco que SS devuelve conserva tambien `uploadId` cuando la notificacion
original lo incluye. MS valida ese UUID al recibir la respuesta y publica el mismo
frame a cada servidor. No es necesario modificar SS ni agregar correlacion persistida
para transportar este campo. Los avisos anteriores sin uploadId siguen siendo validos.
