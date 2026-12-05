# messaging-service

Microservicio de **mensajería en tiempo real** de Discordia (Python 3.13 + FastAPI + WebSocket).
Entrega mensajes de canales y mensajes directos a los usuarios conectados, conserva el historial y
propaga eventos entre instancias mediante RabbitMQ.

No accede a bases de datos de otros servicios y no se publica directamente al cliente: el tráfico
entra por el API Gateway, que valida el JWT y mantiene el proxy WebSocket.

## Índice

- [Setup local](#setup-local)
- [Comandos](#comandos)
- [Configuración](#configuración)
- [Historial y reconexión (Entrega 1b)](#historial-y-reconexión-entrega-1b)
  - [Búsqueda de mensajes](#búsqueda-de-mensajes)
- [Mensajes directos](#mensajes-directos)
  - [Routing dirigido entre instancias](#routing-dirigido-entre-instancias)
- [Preparar la carga de un adjunto](#preparar-la-carga-de-un-adjunto)
  - [Confirmación asíncrona de la carga](#confirmación-asíncrona-de-la-carga)
  - [Comprobar el vínculo de un adjunto de canal](#comprobar-el-vínculo-de-un-adjunto-de-canal)
  - [Autorizar la descarga de un adjunto de DM](#autorizar-la-descarga-de-un-adjunto-de-dm)
  - [Cierre de preparaciones abandonadas](#cierre-de-preparaciones-abandonadas)
  - [Baja física de adjuntos vinculados](#baja-física-de-adjuntos-vinculados)
- [Contrato OpenAPI](#contrato-openapi)
- [Eventos y recuperación](#eventos-y-recuperación)
  - [Eventos para notificaciones push](#eventos-para-notificaciones-push)
  - [Avisos por canal y despacho local](#avisos-por-canal-y-despacho-local)
  - [Avisos por servidor](#avisos-por-servidor)
  - [Estado de actividad](#estado-de-actividad)
  - [Vigencia del WebSocket](#vigencia-del-websocket)
- [Estado](#estado)
- [Prueba end-to-end](#prueba-end-to-end)
  - [Aviso de miniatura con Messaging y LavinMQ](#aviso-de-miniatura-con-messaging-y-lavinmq)
  - [Stack completo](#stack-completo)

- [Plan de API de adjuntos](docs/plans/MESSAGE_ATTACHMENT_API_PLAN.md)
  - [Plan de notificaciones en tiempo real](docs/plans/implementacion-notificaciones-tiempo-real.md)
  - [ADRs](docs/adr)

## Setup local

Requisitos:

- WSL o Linux;
- Python 3.13+;
- `uv`;
- PostgreSQL (base propia `discordia_messaging`), un broker AMQP 0-9-1 (LavinMQ o RabbitMQ)
  y acceso al mismo Redis que usa el Gateway para revocar sesiones.

```bash
uv sync
cp .env.example .env
# Completar las URLs y credenciales en .env según el stack local
make run
```

Probes internos (no publicados por el gateway):

- `GET /internal/livez`: proceso y event loop responden;
- `GET /internal/readyz`: PostgreSQL disponible.

[Volver al índice](#índice)

## Comandos

| Comando | Qué hace |
|---|---|
| `make sync` | Instala exactamente las dependencias de `uv.lock` |
| `make lock` | Actualiza `uv.lock` desde `pyproject.toml` |
| `make run` | Ejecuta la app con recarga local |
| `make test` | Corre los tests con reporte de cobertura |
| `make test-notifications` | Corre las pruebas de avisos con un stack Docker aislado por caso |
| `make lint` | Valida estilo y formato con Ruff |
| `make fmt` | Autoformatea y corrige lo que Ruff pueda arreglar solo |
| `make pre-commit` | Ejecuta todos los hooks sobre el repositorio |
| `make openapi` | Regenera `docs/openapi/openapi.json` desde la app (ADR-005) |
| `make docker-build` | Construye la imagen local de producción |

`uv.lock` se versiona para que CI y Docker produzcan instalaciones reproducibles.

[Volver al índice](#índice)

## Configuración

| Variable | Descripción | Valor local |
|---|---|---|
| `SERVICE_NAME` | Nombre usado en logs | `messaging-service` |
| `ENVIRONMENT` | Entorno lógico | `development` |
| `HOST` | Host de la app | `0.0.0.0` |
| `PORT` | Puerto de escucha | `8080` |
| `LOG_LEVEL` | Nivel de logging | `INFO` |
| `DATABASE_URL` | PostgreSQL propio del servicio | PostgreSQL local |
| `RABBITMQ_URL` | URI AMQP/AMQPS del broker | broker local |
| `REDIS_URL` | Redis compartido con el Gateway para sesiones revocadas y caché de autorización | Redis local |
| `MESSAGING_EVENTS_EXCHANGE` | Exchange direct de eventos entre instancias | `messaging.events.v2` |
| `CHAT_PUSH_EVENTS_ENABLED` | Publica altas de DMs y canales para Notifications Service | `true` |
| `SERVER_EVENTS_EXCHANGE` | Exchange topic de eventos de Server Service | `server.events` |
| `SERVER_REQUESTS_EXCHANGE` | Exchange topic de solicitudes a Server Service | `request-to.server` |
| `USER_EVENTS_EXCHANGE` | Exchange topic de avisos de User Service | `users.events` |
| `VOICE_EVENTS_EXCHANGE` | Exchange topic de avisos de Voice Service (llamadas privadas) | `voice.events` |
| `SEGMENTED_EVENT_HANDLING` | Restringe el consumo de avisos de origen a los grupos configurados | `false` |
| `EVENT_HANDLING_GROUPS` | Lista JSON obligatoria en modo segmentado, por ejemplo `["users.profile"]` | sin valor |
| `CHANNEL_DELETED_QUEUE` | Cola durable de borrados de canal | `messaging.channel.deleted.v1` |
| `CHANNEL_DELETED_ROUTING_KEY` | Routing key del evento `channel.deleted` | `channel.deleted.v1` |
| `DISCORDIA_JWT_SECRET` | Secreto HS256 compartido con el Gateway (≥32 bytes) | secreto local |
| `JWT_ISSUER` | Emisor esperado del access token | `https://gateway.discordia.local` |
| `SERVER_SERVICE_URI` | API interna de Server Service | `http://localhost:8083` |
| `USER_SERVICE_URI` | API interna de User Service | `http://localhost:8082` |
| `INTERNAL_SERVICE_SECRET` | Credencial interna hacia Server/User Service (≥32 bytes) | secreto local |
| `MAX_MESSAGE_LENGTH` | Largo máximo de un mensaje | `2000` |
| `MAX_SUBSCRIPTIONS_PER_CONNECTION` | Canales suscritos por conexión | `100` |
| `SESSION_REVOKED_EXCHANGE` | Exchange fanout de revocaciones de sesión del Gateway | `auth.session.revoked.v1` |
| `SESSION_REVOCATION_FALLBACK_SECONDS` | Reconciliación batch por proceso para eventos perdidos | `300` |
| `CHANNEL_ACCESS_CACHE_ENABLED` | Activa la caché Redis de autorizaciones de canal | `false` |
| `CHANNEL_ACCESS_CACHE_TTL_SECONDS` | Vigencia de una autorización cacheada | `30` |
| `CHANNEL_ACCESS_CACHE_STALE_IF_ERROR_SECONDS` | Ventana para servir una entrada vencida si Server Service no responde | `300` |
| `CHANNEL_ACCESS_CACHE_REVISION_TTL_SECONDS` | Vigencia de las claves de revisión; debe superar la retención de las entradas | `86400` |
| `CHANNEL_ACCESS_CACHE_KEY_PREFIX` | Prefijo de claves de la caché en Redis | `messaging:auth` |
| `PRESENCE_ENABLED` | Activa el estado de actividad (usa `REDIS_URL`) | `true` |
| `PRESENCE_KEY_PREFIX` | Prefijo de claves del estado de actividad en Redis | `messaging:presence` |
| `PRESENCE_CONNECTION_TTL_SECONDS` | Vencimiento de una conexión si su réplica deja de renovarla | `60` |
| `PRESENCE_REFRESH_SECONDS` | Cada cuánto renueva una réplica sus conexiones | `20` |
| `PRESENCE_OFFLINE_GRACE_SECONDS` | Espera antes de avisar "desconectado" tras el último socket | `10` |
| `PRESENCE_SWEEP_SECONDS` | Cada cuánto se revisa la agenda de usuarios a recalcular | `5` |
| `CHANNEL_ACCESS_CACHE_REDIS_URL` | Redis exclusivo de la caché; si está vacío usa `REDIS_URL` | sin valor |
| `AUTHORIZATION_EVENTS_QUEUE` | Cola durable de avisos de autorización | `messaging.authorization.changed.v1` |
| `AUTHORIZATION_CHANGED_ROUTING_KEY` | Routing key de los avisos de autorización | `server.authorization.changed.v1` |
| `CHANNEL_ACCESS_TIMEOUT_SECONDS` | Timeout de la consulta de autorización | `3.0` |
| `RESYNC_LIMIT` | Tope del delta de reconexión por WebSocket | `200` |
| `HISTORY_DEFAULT_LIMIT` | Página por defecto del historial REST | `50` |
| `HISTORY_MAX_LIMIT` | Página máxima del historial REST | `100` |
| `SEARCH_DEFAULT_LIMIT` | Resultados por defecto de la búsqueda | `20` |
| `SEARCH_MAX_LIMIT` | Resultados máximos de la búsqueda | `50` |

En entornos desplegados, `DATABASE_URL`, `RABBITMQ_URL`, `REDIS_URL`, `DISCORDIA_JWT_SECRET` e
`INTERNAL_SERVICE_SECRET` provienen de Secret Manager. `REDIS_URL` debe apuntar al mismo Redis que
usa el Gateway. `RABBITMQ_URL` debe usar `amqps://` contra el broker administrado
(LavinMQ/CloudAMQP) y `MESSAGING_EVENTS_EXCHANGE` puede quedar con su valor por defecto. Del lado
del gateway, `MESSAGING_WS_URI` debe ser `wss://` y `MESSAGING_SERVICE_URI` `https://`. Nunca se
debe commitear un `.env` real.

[Volver al índice](#índice)

## Historial y reconexión (Entrega 1b)

El historial se consulta a través del gateway, que valida el JWT y enruta hacia este servicio:

```text
GET /api/v1/channels/{channelId}/messages?before=<seq>&limit=<n>
GET /api/v1/channels/{channelId}/messages?after=<seq>&limit=<n>
Authorization: Bearer <JWT>
```

- `items` viene en orden cronológico ascendente por `seq`; los borrados no aparecen.
- `before` y `after` son cursores exclusivos y no se combinan; `limit` por defecto 50, máximo 100.
- `nextBefore` y `nextAfter` son los cursores de la página (menor y mayor `seq`); `null` si está vacía.
- `nextChangeSeq` es el mayor `changeSeq` de la página y siembra el cursor de cambios de la
  reconexión; `0` si la página está vacía.
- Errores con Problem Details (RFC 9457): 401 sin token, 403 sin `view_channels`, 404 canal
  inexistente, 422 parámetros inválidos, 500/503 fallas internas.

[Volver al índice](#índice)

### Búsqueda de mensajes

La búsqueda se acota a los canales de texto visibles de un servidor:

```text
GET /api/v1/channels/search?serverId=<uuid>&q=<texto>&author=<username>&limit=<n>&offset=<n>
Authorization: Bearer <JWT>
```

- `q` busca una subcadena sin distinguir mayúsculas; `author` es un username exacto. Se puede
  enviar uno o ambos.
- Los canales los resuelve Server Service (`view_channels`): un servidor ajeno o sin canales
  visibles devuelve `items: []`.
- Los resultados llegan del más reciente al más viejo, sin mensajes borrados; `limit` por
  defecto 20, máximo 50. `total` informa cuántas coincidencias hay para paginar con `offset`.

Para reconectar sin perder mensajes, el cliente guarda el último `seq` y el último `changeSeq` por
canal y envía `subscribe {channelId, afterSeq, afterChangeSeq}`. El servidor responde
`subscribed {resynced: true}` y reenvía el delta: `message.created` para altas,
`message.updated` para ediciones de mensajes anteriores al cursor y `message.deleted` para
borrados. Si el delta supera `RESYNC_LIMIT`, responde `resync_required` y el cliente recarga la
última página por REST.

[Volver al índice](#índice)

## Mensajes directos

Un DM se envía por el mismo WebSocket con `dm.send`:

```text
{"type":"dm.send","recipientUsername":"mateo","content":"hola","nonce":"<uuid>"}
```

- El autor siempre sale del token; el cliente solo indica el destinatario.
- La conversación se crea con el primer mensaje y su id es determinístico para el par de
  usernames. Dos primeros envíos concurrentes no duplican la conversación.
- Antes de crear la conversación, Messaging consulta la política de contacto a User Service:
  `GET /internal/users/dm-policy?sender=<username>&recipient=<username>` con la credencial
  interna. Si el destinatario no existe responde `recipient_not_found`; si hay un bloqueo en
  cualquier dirección responde `blocked`; si User Service no responde, el envío falla con
  `internal_error` (fail-closed).
- La misma política se aplica al preparar un adjunto de DM. El historial previo no se borra:
  un bloqueo solo impide nuevos contactos.
- El `ack` incluye `conversationId`. El evento `message.created` de un DM lleva
  `message.conversationId` y se entrega a **ambas partes** si están conectadas.
- La edición y el borrado usan los mismos frames con prefijo DM:

```text
{"type":"dm.edit","messageId":"<uuid>","content":"nuevo texto","nonce":"<uuid>"}
{"type":"dm.delete","messageId":"<uuid>","nonce":"<uuid>"}
```

- Solo el autor puede editar o eliminar su DM; no hay moderación en conversaciones privadas.
- La edición se propaga como `message.updated` y el borrado como `message.deleted`, ambos con
  `conversationId`, dirigidos a los dos participantes.
- El listado y el historial se consultan por REST:

```text
GET /api/v1/conversations
GET /api/v1/conversations/{conversationId}/messages?before=<seq>&after=<seq>&limit=<n>
GET /api/v1/conversations/{conversationId}/messages/search?q=<texto>&author=<username>
PUT /api/v1/conversations/{conversationId}/read-state
```

- Solo los participantes pueden ver el historial, buscar o marcar lectura; el resto recibe 404.
- Errores del protocolo: `recipient_not_found`, `blocked`, `invalid_payload`,
  `conversation_not_found`, `nonce_conflict`, `forbidden`, `not_found` e `internal_error`.

[Volver al índice](#índice)

### Routing dirigido entre instancias

Cada instancia bindea `dm.user.<username>` por cada usuario con conexiones locales. Al enviar un
DM, el publisher publica un evento dirigido al autor y otro al destinatario, cada uno con su
`targetUsername` como routing key. RabbitMQ solo entrega esos eventos a las instancias que tienen
conectado al usuario correspondiente; no hay broadcast a todas las instancias. Si el destinatario
está desconectado, esa copia no matchea ninguna cola y el mensaje queda en PostgreSQL para el
historial y el contador de no leídos.

El diseño está en [ADR-014](docs/adr/ADR-014_Routing_Dirigido_DMs.md). El bloqueo de usuarios se
resuelve con la política de contacto de User Service y se documenta en
[ADR-020](docs/adr/ADR-020_Bloqueo_Usuarios_DMs.md).

[Volver al índice](#índice)

## Preparar la carga de un adjunto

Con `BIS_MESSAGE_UPLOAD_URI` configurada con la URL HTTPS del servicio BIS en
Cloud Run, MS usa un ID token de su identidad de ejecución, con esa URL como
audiencia. La identidad de MS necesita permiso de invocación en BIS. El
proveedor del token queda separado del cliente HTTP para el cambio a Microsoft
Entra ID durante la migración a Azure.

En el WebSocket autenticado, enviar `attachment.prepare` con `requestId` (UUID),
`filename` y exactamente uno de `channelId` o `recipientUsername`. MS toma el
actor de la sesión. Para un canal consulta directamente sus permisos de
visualización y envío en Server Service. Para DM verifica el destinatario.
Responde `attachment.prepared` con el mismo `requestId`, `uploadId`, `method`,
`url`, `headers` y `expiresAt`. Subir los bytes directamente a GCS con el
método y las cabeceras devueltos. Reutilizar `requestId` al reintentar la misma
preparación y generar otro si el intento venció.

Para vincular un archivo, enviar `attachmentUploadId` en `message.send` o
`dm.send`. El vínculo se guarda con el mensaje y es exclusivo. `content` sigue
siendo un string. Puede estar vacío cuando se vincula un adjunto válido. También
se puede quitar todo el texto al editar si el mensaje conserva su adjunto. Si
el texto consta solo de espacios se guarda como `""`. Los mensajes sin texto
y sin adjunto se rechazan.
Las preparaciones nuevas permiten vincular el adjunto hasta 24 horas después
de vencer la URL de carga. Al cumplirse el plazo, un envío nuevo devuelve
`attachment_unavailable`. La repetición de un envío ya confirmado conserva
su resultado. Las preparaciones sin plazo registrado conservan la política
anterior hasta que se pueda registrar su vencimiento desde BIS.
El ACK, el evento y el historial muestran `attachment.status` en `confirmed`
cuando MS ya recibió la confirmación de FS y en `pending` mientras la espera.
MS devuelve como `attachment.filename` el nombre de presentación registrado
al preparar la carga.
El nombre se guarda sin espacios exteriores y debe tener hasta 255 caracteres,
sin separadores de ruta ni caracteres de control. Cuando falta el nombre en un
registro anterior, el campo se omite. El estado actual se consulta bajo demanda con
`attachment.check` (`requestId`, `uploadId` y, para lectores, `messageId`).
La respuesta `attachment.status` devuelve `pending`, `confirmed` o `closed`.
Ante un `412` al repetir el PUT, consultar el intento propio antes de dar la
carga por confirmada.

[Volver al índice](#índice)

### Confirmación asíncrona de la carga

`BIS_MESSAGE_ATTACHMENT_CONFIRMATION_ENABLED` habilita el consumidor y vale
`false` por defecto. Habilitarlo antes de activar el emisor de FS, con permiso
para declarar el exchange directo durable `message.attachment-upload.v1` y
vincular la cola durable compartida `messaging.attachment-upload.confirmed.v1`.
La ruta es `message.attachment.upload.confirmed.v1`. La publicación de esa
ruta requiere la identidad de FS.

El JSON de `MessageAttachmentUploadConfirmed.v1` tiene `event_type`, `event_id`,
`upload_id`, `generation` y `confirmed_at`. `message_id`, `event_id` y
`upload_id` son el mismo UUID canónico porque FS confirma una sola generación
por reserva. La generación es un entero positivo de 64 bits con signo y
`confirmed_at` es UTC con hasta seis decimales y sufijo `Z` o `+00:00`. FS
preserva los campos en cada replay y publica de forma persistente con confirm.

MS guarda la confirmación en la preparación antes del ACK. Admite entregas
duplicadas y confirmaciones previas al vínculo. Una notificación tardía
conserva cerradas las preparaciones cerradas y los mensajes borrados. Un
conflicto conserva la confirmación original y genera un WARN. Si falla el
commit o todavía falta la preparación, permite una reentrega inmediata.
Luego rechaza la entrega y la recuperación queda a cargo del replay.
`attachment.check` continúa consultando a FS bajo demanda.
La descarga verifica el acceso en cada solicitud.

`BIS_MESSAGE_ATTACHMENT_REPLAY_ENABLED` vale `false` por defecto. Con el
consumidor de confirmaciones habilitado, el barrido compartido de 12 horas pide
replay para adjuntos pendientes de mensajes visibles. Publica
`MessageAttachmentUploadReplayRequested.v1` en el exchange directo durable
`message.attachment-upload-replay.v1` con ruta
`message.attachment.upload.replay.requested.v1`. FS republica la confirmación
original si existe. Si la reserva está cerrada, FS envía
`MessageAttachmentUploadReplayClosed.v1` por el exchange de confirmación y ruta
`message.attachment.upload.replay.closed.v1` a una cola durable de MS. Los dos
mensajes incluyen `event_type` y `upload_id`; el `message_id` coincide con
`upload_id`. MS registra el cierre de la preparación pendiente y deja de
pedir replay. El despliegue requiere habilitar el receptor y el emisor en FS.

[Volver al índice](#índice)

### Comprobar el vínculo de un adjunto de canal

Con `BIS_MESSAGE_DOWNLOAD_ENABLED=true`, FS consulta a Messaging en cada
solicitud de firma mediante
`GET /internal/message-attachments/{uploadId}/channel-link?channelId={channelId}`
con `Authorization: Internal <credencial interna>`. Messaging responde `204`
si el adjunto sigue vinculado a un mensaje vigente de ese canal y `404` en el
resto de los casos de vínculo. FS también comprueba `view_channels` con
Servers Service.

El commit del borrado lógico marca el corte. Las consultas posteriores
devuelven `404`. Una solicitud que ya obtuvo autorización antes del commit
puede terminar y las URLs emitidas conservan su vencimiento. El borrado en MS
se confirma sin hacer una llamada HTTP a FS. Cuando la baja física está
habilitada, el mismo commit guarda la obligación y MS dispara su publicación
por LavinMQ.

[Volver al índice](#índice)

### Autorizar la descarga de un adjunto de DM

Con `BIS_MESSAGE_DOWNLOAD_ENABLED=true`, BIS consulta a Messaging por cada
solicitud de firma mediante
`GET /internal/message-attachments/{uploadId}/dm-authorization?conversationId={conversationId}&username={actor}`
con `Authorization: Internal <credencial interna>`. Messaging devuelve `200`
con `message_id` si el usuario pertenece al DM y el adjunto sigue vinculado
a un mensaje visible, o `404` en el resto de los casos de autorización. La
consulta lee el estado confirmado. Tras confirmar un borrado, las consultas
posteriores quedan denegadas.

[Volver al índice](#índice)

### Cierre de preparaciones abandonadas

`BIS_MESSAGE_ATTACHMENT_CLEANUP_ENABLED` habilita el consumidor de cierre de
LavinMQ y vale `false` por defecto. Messaging confirma el cierre en PostgreSQL
antes de publicar su decisión. Un adjunto consumido por un mensaje permanece
protegido aunque se haya borrado el mensaje. Habilitar este consumidor junto
con el despacho y la recepción del resultado en BIS.

[Volver al índice](#índice)

### Baja física de adjuntos vinculados

`BIS_LINKED_ATTACHMENT_DELETION_ENABLED` vale `false` por defecto. Si se
habilita, el borrado de un mensaje de canal o DM guarda la obligación de
borrar su adjunto en el mismo commit. Messaging publica el comando de
inmediato en el exchange directo `message.attachment-deletion.v1`.

Un proceso de Messaging consulta PostgreSQL una vez por semana y reenvía
las obligaciones elegibles que siguen sin resultado, con el mismo ID. Al
habilitar `BIS_MESSAGE_ATTACHMENT_REPLAY_ENABLED`, el barrido de 12 horas
reenvía las que ya tienen publisher confirm y el semanal publica las que
todavía carecen de ese confirm. El
evento `attachment_deletion_weekly_pending` se emite como `WARN` por cada
baja relevada, antes del reenvío, con los IDs de baja, adjunto y mensaje y el
indicador `publication_confirmed`. El consumidor de resultados guarda
`COMPLETED` o `FAILED` antes del ACK. La
notificación al cliente usa el borrado lógico. El espacio se recupera después
de la baja en BIS y de la retención aplicable en GCS.

[Volver al índice](#índice)

## Contrato OpenAPI

El contrato REST se genera desde la app (FastAPI/Pydantic, ADR-005) y se versiona en
`docs/openapi/openapi.json`; se regenera con `make openapi`. CI verifica que no haya drift, detecta
breaking changes contra `main` con `oasdiff` y corre `Schemathesis` contra el servicio levantado.
El gateway publica el spec en `/messaging/openapi.json` y lo agrega a su Swagger UI central.

El backoffice consulta `GET /api/v1/admin/messages/activity` para resumir actividad de canales en
un expediente. El endpoint requiere `STAFF`, acepta un `username` o una lista de `channelId`, y no
expone contenido ni incluye mensajes directos.

[Volver al índice](#índice)

## Eventos y recuperación

Para los avisos de actualización de vistas, ver la
[propuesta de topología y migración](docs/realtime-notifications.md).

Por defecto, Messaging consume todos los grupos de avisos registrados. Con
`SEGMENTED_EVENT_HANDLING=true`, consume solo los grupos de `EVENT_HANDLING_GROUPS`.
Una lista vacía deshabilita el consumo de origen en esa instancia. La entrega a WebSockets
y la purga de canales siguen activas. Cada grupo seleccionado registra un consumidor local
para su cola compartida y usa el prefetch de 4 del canal AMQP predeterminado. Las colas de
avisos de origen se declaran con un TTL de mensajes de 30 segundos (`x-message-ttl=30000`).
Si un entorno de prueba ya tiene una cola de avisos declarada sin ese argumento, recrearla
con los consumidores detenidos antes de iniciar esta versión. Los avisos pendientes se
descartan al recrearla.

El WebSocket recibe `subscribe`, `unsubscribe`, `watch.refresh`, `ping`, `message.send`,
`message.edit`, `message.delete`, `dm.send`, `dm.edit` y `dm.delete`. Emite:

- `ready`, `subscribed`, `resync_required`, `pong`, `ack` y `error` como respuestas locales.
- `message.created`, `message.updated` y `message.deleted` para mensajes de canal y DMs.
  El frame identifica el canal con `channelId` o el DM con `conversationId`.
- `channel.activity` para mensajes nuevos en canales observados que el socket no tiene abiertos.
  El registro local lo deriva de `message.created`.

En AMQP, los eventos de canal son `message.created`, `message.updated` y `message.deleted`
y se publican con el UUID del canal como routing key. Los de DM llevan el prefijo
`dm.message.` y se publican con `dm.user.<username>`, una copia por participante.
El exchange `direct` compara esas claves con los bindings exactos de cada cola de instancia.
Por separado, el evento externo `channel.deleted` se consume desde una cola durable y dispara
la purga física de los mensajes del canal. Ese evento no se reenvía al WebSocket.

La purga y el envío se coordinan con la tabla `scope_guards` (migración 015). El envío crea la
guarda si falta y la bloquea con `FOR SHARE` dentro de la misma transacción del `INSERT`; la
purga hace un `UPSERT` de `deleted_at` y borra los mensajes en una sola transacción. Si la purga
gana la carrera, el envío en vuelo encuentra la guarda marcada y responde `channel_not_found`.
Si el envío gana, la purga espera su commit y después borra el mensaje. Así no queda un mensaje
huérfano entre la autorización contra Server Service y la persistencia.

El `ack` WebSocket confirma el resultado persistido. La publicación en vivo es best-effort
y puede perderse. El delta usa dos cursores: `afterSeq` recupera las altas y los tombstones con
`seq` mayor al cursor; `afterChangeSeq` recupera ediciones y borrados de mensajes que ya
existían antes del cursor. Cada alta, edición y borrado lógico avanza `change_seq` sin cambiar
el `seq` original. El cliente aplica las ediciones por `id` y conserva el orden histórico por
`seq`. En DMs se usa el historial REST. Los valores de `seq` son globales y los saltos numéricos
dentro de un canal son normales.

[Volver al índice](#índice)

### Eventos para notificaciones push

Con `CHAT_PUSH_EVENTS_ENABLED=true`, el alta de un mensaje publica un evento en el exchange
topic `notifications.message.created.v1` después del commit. Las rutas son
`message.notification.dm.<recipientKey>.v1` y
`message.notification.server.<serverId>.canal.<channelId>.v1`.
`recipientKey` usa Base64 URL-safe sin padding sobre el username canónico del destinatario.
El payload conserva el username y lleva como máximo los primeros 40 puntos de código Unicode
del mensaje en `contentSlice`. El envío al broker es best effort, con un límite de espera de
un segundo. Un reenvío con el mismo nonce devuelve el mensaje existente y omite otra publicación.

Para verificar ambas rutas con un MS real, LavinMQ y PostgreSQL aislados:

```bash
uv run --locked --group integration pytest --notification-compose tests/integration/test_chat_push_publish.py
```

PostgreSQL guarda mensajes, conversaciones directas y cursores de lectura por usuario y
ámbito. Los sockets y sus intereses viven en memoria de cada instancia. Redis se consulta
para comprobar la revocación de la sesión.

[Volver al índice](#índice)

### Avisos por canal y despacho local

`AudiencePublisher.publish_to_channel(channel_id, event_id, frame, delivery="all")`
publica una copia AMQP con el UUID del canal como clave. El modo viaja en
`audience.delivery` y cada instancia selecciona sus destinatarios locales:

| Modo | Destinatarios |
|---|---|
| `subscribers` | Sockets con una suscripción explícita al canal. |
| `observers` | Sockets que observan la actividad del canal sin estar suscritos. |
| `all` (predeterminado) | Ambos conjuntos, una vez por socket. |

La suscripción se registra con `subscribe`; la observación se obtiene de los canales
visibles de SS al conectar y con `watch.refresh`. Ambos intereses pueden coexistir.
MS conoce esos registros, no la pantalla que está mostrando el frontend.

El frame tipado `channel-refresh {channelId}` se conserva **solo para pruebas** del
despacho por canal. Su significado de recarga es provisional: no representa un flujo de
negocio aprobado ni tiene productor de negocio o manejador frontend. Si un flujo real
lo necesita, habrá que revisar su nombre, payload y semántica antes de adoptarlo; si
ningún flujo lo necesita, se eliminará. Solo se admite para la audiencia del mismo canal.
Su definición provisional está en
[AsyncAPI](docs/asyncapi/realtime-notifications.yaml).

`AudienceDispatcher` fija el flujo de selección y envío. `ChannelDispatcherFactory`
resuelve los tres modos; `UserDispatcherFactory` y `ServerDispatcherFactory` conservan
las políticas actuales: conexiones del usuario y observadores del servidor. Estas
factories actúan en la entrega local, después de validar el aviso y su routing key.
La selección usa un snapshot bajo lock; el envío y la limpieza de sockets fallidos
ocurren fuera del lock. El modo no agrega colas ni bindings.

Las pruebas entre réplicas están en `tests/integration/test_notification_replicas.py` y
se incluyen en `make test-notifications`. Cada caso inicia tres réplicas de MS con
puertos dinámicos y un único Lavin, Redis y PostgreSQL compartidos por ese caso.
Primero se inicializa el esquema con una réplica y luego se escala a tres; no se prueba
el arranque simultáneo de migraciones contra una base vacía. Se simula SS por HTTP/AMQP.
El límite predeterminado sigue siendo dos casos concurrentes; para reducir consumo usar
`make test-notifications NOTIFICATION_TEST_WORKERS=1`.

[Volver al índice](#índice)

### Avisos por servidor

La consulta asíncrona de membresías está conectada según el
[contrato AMQP de membresías](docs/asyncapi/server-membership.md). Tras intentar el aviso
al dueño, Messaging solicita sus servidores en `request-to.server`. Las respuestas de
`server.events` se procesan en el grupo `server.membership`, con cola compartida
`messaging.realtime.server.membership`, TTL de 30 segundos y prefetch 4. Una resolución
válida publica el `thumbnail-refresh` original por cada `server.<id>`. No se guardan
solicitudes pendientes ni se vuelve a notificar al dueño desde la respuesta.

La miniatura y el estado de actividad también llegan a los contactos de DM del dueño, aunque no
compartan un servidor: tras publicar al dueño, Messaging busca en `dm_conversations` con quién
tiene conversaciones (hasta 200, en el mismo orden que su lista de DMs: por último mensaje) y publica el mismo frame en la audiencia de usuario
de cada uno. Estos dos frames nunca van a un canal.

El frame `thumbnail-refresh` contiene `username` y, para publicaciones nuevas de US,
`uploadId`. MS valida el UUID y lo conserva en la entrega directa, en el contexto
que SS devuelve y en el reparto por servidor. Acepta avisos anteriores sin el campo y
lo omite del frame en ese caso. Desplegar MS antes del productor actualizado de US.
El ID identifica la carga; no es una URL ni una revision de TN o recorte. El cliente
consulta el endpoint de TN para obtener la imagen vigente y su crop sin consultar el
perfil ni el avatar original. El crop pertenece al AvatarUpload de US y no esta aplicado
a los bytes de TN. Un PATCH de crop por si solo no genera actualmente este aviso.

El frame `{"type":"server.watch.set","serverId":"<uuid>","requestId":"<uuid>"}` reemplaza
el servidor observado en esa conexión. Enviar `serverId: null` retira el interés. Messaging
usa el username del JWT y pide a Server Service autorización en
`GET /internal/servers/{serverId}/watch-authorization`. Si la autorización o el enlace
fallan durante un cambio, la conexión queda sin servidor observado.

El alta o la baja se confirma con `server.watch.set.ack`, que incluye `serverId` y
`requestId`. Un fallo devuelve un frame `error` con el mismo `requestId` cuando es válido.
El primer observador local crea el binding `server.<id>` en la cola de audiencia de su
réplica. El último lo libera al salir o desconectarse. El aviso dirigido al servidor se
entrega solo a los sockets que lo observan. Esta suscripción es independiente de las de canal.

[Volver al índice](#índice)

### Estado de actividad

Messaging calcula lo que ven los demás combinando dos datos:

- **Conexión:** cada socket abierto se registra en Redis (`messaging:presence:connections:<username>`)
  con un vencimiento que la réplica renueva cada `PRESENCE_REFRESH_SECONDS`. Si la réplica se
  cae, sus conexiones vencen solas.
- **Estado elegido** (`ONLINE`, `IDLE`, `DO_NOT_DISTURB`, `HIDDEN`): lo publica User Service en
  `users.presence.state-changed.v1` cada vez que cambia, manual o por inactividad. Se consume en
  el grupo `users.presence` (cola `messaging.realtime.users.presence`) y se guarda en Redis. Si
  todavía no llegó ningún evento de un usuario, se pide a
  `GET /internal/users/{username}/presence-state`.

| Conexión | Estado elegido | Lo que ven los demás |
|---|---|---|
| Sí | `ONLINE` | `online` |
| Sí | `IDLE` | `idle` |
| Sí | `DO_NOT_DISTURB` | `do-not-disturb` |
| Sí | `HIDDEN` o desconocido | `offline` |
| No | cualquiera | `offline` |

Al cerrar el último socket no se avisa enseguida: la agenda compartida (`messaging:presence:checks`)
lo revisa después de `PRESENCE_OFFLINE_GRACE_SECONDS`, para que una reconexión (por ejemplo al
renovar el token) no se vea como un corte. Todas las réplicas revisan la agenda cada
`PRESENCE_SWEEP_SECONDS`; la que retira a un usuario lo recalcula.

Solo se avisa cuando cambia lo visible, con el frame `{"type":"presence-refresh","username":"..."}`.
Como los demás avisos, es una invalidación: va a los otros sockets del usuario, a sus contactos de
DM y, por la consulta de membresías, a quienes observan sus servidores (`server.<id>`). El cliente
consulta el estado con:

```json
{"type": "presence.query", "requestId": "<uuid>", "usernames": ["ana", "bruno"]}
```

y recibe `{"type": "presence.statuses", "requestId": "<uuid>", "statuses": {"ana": "online",
"bruno": "offline"}}`. Se aceptan hasta 100 usernames por consulta. Si el estado de actividad está
deshabilitado (`PRESENCE_ENABLED=false`), responde un `error` con código `presence_unavailable`.
Una falla de Redis no corta el chat: la conexión sigue y el estado se corrige en la próxima revisión.

[Volver al índice](#índice)

### Vigencia del WebSocket

Messaging valida la firma HS256, el emisor y `exp` al conectar. Usa `sub` como identidad
y `sid` como identificador de sesión. Al abrir el socket programa el cierre para `exp` y
consulta periódicamente si existe `auth:revoked-session:<sid>` en el Redis del Gateway.
El cierre por token inválido, vencimiento o revocación usa el código `4401`. Si Redis no
permite comprobar la sesión, la verificación falla de forma cerrada.

Cuando un usuario deja de ser miembro de un servidor (`server.authorization.changed` con
razón `member_banned`, `member_kicked` o `member_left`), sus sockets abiertos dejan de recibir
lo que pasa ahí: se quitan las suscripciones a sus canales, los canales observados y el
servidor observado. El resto de la conexión (otros servidores y DMs) sigue igual. A diferencia
de la invalidación de la caché, que usa la cola compartida `AUTHORIZATION_EVENTS_QUEUE`, este
corte usa una cola exclusiva por réplica sobre la misma routing key, para que cada una corte sus
propios sockets.

[Volver al índice](#índice)

## Estado

Funcionalidad implementada: conexión WebSocket autenticada,
suscripción a canales con autorización contra Server Service, envío con validaciones, persistencia
en PostgreSQL, alta idempotente por `nonce`, historial REST paginado, búsqueda de mensajes
en canales visibles, estados de lectura, reconexión por `afterSeq` con `resync_required`,
propagación con RabbitMQ, edición por el autor, borrado lógico con autor o
`manage_messages`, bloqueo de palabras prohibidas por servidor (incluidas sus variantes leet,
como `h0la`, `hol4` y `h0l4`), conversaciones directas creadas al primer mensaje, entrega
dirigida a ambos participantes, listado/historial/no leídos de DMs, validación de existencia
del destinatario y bloqueo bidireccional de contactos.

Pendiente para las siguientes iteraciones: menciones, adjuntos y reacciones.
El diseño de canales está en
[ADR-011](docs/adr/ADR-011_Mensajeria_Tiempo_Real.md), el routing de DMs en
[ADR-014](docs/adr/ADR-014_Routing_Dirigido_DMs.md) y la entrega best-effort sin outbox en
[ADR-013](docs/adr/ADR-013_Sin_Outbox_Eventos_Mensajeria.md).

[Volver al índice](#índice)

## Prueba end-to-end

[Volver al índice](#índice)

### Aviso de miniatura con Messaging y LavinMQ

Este entorno arranca Messaging, LavinMQ, Redis y el PostgreSQL propio que Messaging necesita
para arrancar. El Gateway, User Service y Server Service pueden permanecer apagados.

```bash
docker compose -f compose.notifications.yaml up --build --wait
```

**Prueba automática con el broker y el WebSocket reales** (desde WSL o Linux, con `uv`):

```bash
make test-notifications
# Para correr los casos de a uno:
make test-notifications NOTIFICATION_TEST_WORKERS=1
```

Testcontainers usa `compose.notifications.yaml` y espera sus comprobaciones de salud.
Cada caso levanta su propio proyecto con puertos dinámicos y elimina sus contenedores,
red y volúmenes al finalizar. El comando usa dos workers de pytest-xdist por defecto.
La imagen de Messaging se construye a partir del código local y Docker reutiliza la
caché de construcción. No hace falta levantar antes el entorno manual.

Si ya tenés el entorno manual levantado y querés probar contra él:

```bash
NOTIFICATION_TEST_AMQP_URL=amqp://guest:guest@127.0.0.1:5672/ \
NOTIFICATION_TEST_WS_URL=ws://127.0.0.1:8080/api/v1/ws \
uv run pytest -q tests/integration/test_notification_websocket.py
```

Los casos generan JWT locales, abren dos sockets del dueño y uno de otro usuario,
inyectan el evento de origen y verifican que solo el dueño reciba `thumbnail-refresh`.
El segundo caso también verifica que un evento inválido se descarte y que el siguiente
evento válido se siga procesando.

La suite gestionada también prueba `server.watch.set` con un stub HTTP de Server Service.
Comprueba el rechazo de un usuario sin acceso, el binding real `server.<id>`, la entrega
al observador autorizado y la eliminación del binding al retirar el interés.
Los tests de suscripciones también admiten `NOTIFICATION_TEST_AMQP_URL` para verificar los
enlaces y el prefetch con el broker real.

**Publicación manual**:

1. Generar un token local para `mateo` desde la raíz del repositorio:

   ```bash
   PYTHONPATH=src uv run python -c '
   from app.core.config import Settings
   from scripts.seed_channel_messages import sign_access_token
   settings = Settings(_env_file=None)
   print(sign_access_token("mateo", secret=settings.discordia_jwt_secret.get_secret_value(),
                           issuer=settings.jwt_issuer, ttl_minutes=5))
   '
   ```

2. Abrir [LavinMQ local](http://localhost:15672) con `guest` / `guest`. Desde la consola
   del navegador, abrir el WebSocket y esperar el frame `ready`:

   ```javascript
   const ws = new WebSocket("ws://127.0.0.1:8080/api/v1/ws?access_token=" +
     encodeURIComponent("PEGAR_TOKEN_LOCAL"));
   ws.onmessage = ({ data }) => console.log(JSON.parse(data));
   ```

3. En **Exchanges → users.events → Publish message**, usar la clave
   `users.profile.thumbnail-updated.v1`, el tipo de contenido `application/json` y este cuerpo:

   ```json
   {
     "eventId": "ce030bdc-1699-4056-927f-2ea74d8e0cbb",
     "source": "users",
     "type": "thumbnail-updated",
     "version": 1,
     "payload": {"username": "mateo", "uploadId": "9c7a6b5d-4936-4a28-9e39-0519a6d2b42a"}
   }
   ```

   El socket debe mostrar `{"type":"thumbnail-refresh","username":"mateo","uploadId":"9c7a6b5d-4936-4a28-9e39-0519a6d2b42a"}`.

Para detener el entorno, usar `docker compose -f compose.notifications.yaml down`.

[Volver al índice](#índice)

### Stack completo

Con el stack completo levantado (`docker compose -f docker-compose.local.yml up --build -d`):

```bash
cd messaging-service
uv run python scripts/e2e_channel_messaging.py
uv run python scripts/e2e_direct_messages.py
```

El script registra usuarios, crea servidor y canal, une a un segundo usuario por invitación y
verifica por WebSocket: handshake, suscripción, entrega en vivo, `ack`, idempotencia por `nonce`,
permisos (`forbidden` para no miembros), rechazos de mensaje vacío o demasiado largo, el delta de
reconexión por `afterSeq` y, por REST a través del gateway, el historial paginado.

El script de DMs registra dos usuarios, verifica la creación de la conversación con el primer
mensaje, la entrega en vivo a ambos, la edición y el borrado propagados, el mensaje pendiente para
un usuario desconectado, el listado, el historial y la marca de lectura. Requiere que User Service exponga
`/internal/users/{username}/exists` y que el gateway enrute `/api/v1/conversations/**`.

Para ver los mensajes persistidos:

```bash
docker compose -f docker-compose.local.yml exec messaging-db \
  psql -U discordia -d discordia_messaging \
  -c "SELECT seq, author_username, content FROM messages ORDER BY seq DESC LIMIT 10;"
```

[Volver al índice](#índice)
