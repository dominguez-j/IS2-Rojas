# Consulta de membresías por AMQP

Estado: Server Service implementa el consumo, la consulta de membresías y la publicación
de respuestas. La conexión de este flujo en Messaging se implementa por separado.

| Mensaje | Exchange de tipo topic | Clave de publicación y enlace |
|---|---|---|
| UserServersMembershipRequest | `request-to.server` | `server.membership.user-servers.v1` |
| UserServersMembershipResponse | `server.events` | `server.membership.user-servers-response.v1` |

Server Service consume solicitudes en una cola compartida entre sus réplicas, con nombre
predeterminado `server.membership.user-servers.v1`. Messaging consumirá respuestas en la
cola compartida `messaging.realtime.server.membership`. Los nombres de exchange son
valores predeterminados del contrato y se configuran por entorno.
Los consumidores enlazan las claves exactas de esta versión.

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
realizará cuando llegue la respuesta, sin retener la solicitud en memoria ni en base de datos.

## Procesamiento en Server Service

1. El consumidor valida la clave exacta y deserializa `UserServersMembershipRequest`.
2. Convierte el contrato en `UserServersMembershipQuery` e invoca
   `ResolveUserServersMembershipUseCase`.
3. `ResolveUserServersMembershipService` abre una transacción de solo lectura e invoca
   `ServerMemberRepositoryPort.findActiveServerIdsByUsername`.
4. El adaptador de persistencia delega en `ServerMemberRepository`. Su consulta JPQL une
   `ServerMemberEntity` con `ServerEntity`, filtra el username y excluye servidores con
   `deletedAt` definido. Selecciona únicamente `m.id.serverId`, ordenado por UUID.
5. El publicador genera el UUID de la respuesta y la publica con el `correlationId`
   original, una vez cerrada la transacción de lectura.

La tabla de membresías es `server_members`. El propietario tiene una membresía creada
por el flujo de creación del servidor. La clave primaria compuesta impide duplicar la
asociación de un usuario con un servidor. La consulta devuelve `List<UUID>`: no carga
entidades JPA ni requiere mapearlas para este método. Los métodos que devuelven miembros
siguen utilizando `ServerMemberMapper` en el adaptador.

Una lista vacía produce `status: resolved`. Una excepción de consulta produce
`status: failed`, sin detalles internos. Una solicitud inválida se registra y descarta.
Los fallos de publicación se registran y descartan, sin reencolar la solicitud.
El consumidor usa confirmación automática al terminar el método y prefetch 4.
No se agrega outbox, inbox, DLX ni DLQ. Las respuestas son no persistentes y el
publicador no espera confirmaciones del broker. La cola compartida es durable, sin TTL
configurado en SS. Ante una desconexión antes del ack puede haber reentrega; no se deduplica.
Este flujo transporta avisos descartables y no debe emplearse como control de autorización.

## Configuración

| Variable | Valor predeterminado | Uso |
|---|---|---|
| `RABBITMQ_URL` | `amqp://guest:guest@localhost:5672` | Conexión al broker compartido. |
| `SERVER_MEMBERSHIP_REQUESTS_EXCHANGE` | `request-to.server` | Exchange topic de solicitudes. |
| `SERVER_MEMBERSHIP_QUEUE` | `server.membership.user-servers.v1` | Cola durable compartida por réplicas. |
| `SERVER_MEMBERSHIP_LISTENER_ENABLED` | `true` | Activa el consumo. No elimina la topología. |
| `SERVER_EVENTS_EXCHANGE` | `server.events` | Exchange topic de respuestas, compartido con otros eventos de SS. |

Las claves de publicación y enlace son constantes del contrato v1. Todas las réplicas
que comparten una cola deben usar la misma configuración. Desactivar el consumidor en
una réplica permite iniciarla sin procesar solicitudes; las pruebas de persistencia lo
desactivan para no requerir un broker real.
