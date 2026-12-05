# ADR-011 — Mensajería en tiempo real

**Estado:** Propuesto

**Proyecto:** Discordia

## Contexto

La épica de Mensajería de la consigna incluye historias obligatorias —**Enviar mensaje en un canal** e **Historial y reconexión**— y optativas —mensajes directos (DMs), editar, eliminar, bloquear usuarios, menciones, adjuntos, reacciones y búsqueda—.

Las decisiones de arquitectura ya tomadas condicionan la solución:

- **ADR-002** asigna los mensajes y el historial al Messaging Service. Un mensaje referencia `author_username` y `channel_id` sin foreign keys hacia otros servicios.
- **ADR-001** define PostgreSQL como persistencia de los mensajes y Redis solo para estado temporal.
- **ADR-004** define WebSocket a través del API Gateway para el tiempo real, RabbitMQ para la propagación de eventos entre instancias y un servicio de mensajería en Python/FastAPI.
- **ADR-003** exige WSS y JWT para autenticar; el Gateway emite tokens HS256 con `subject` = username y comparte el secreto con los servicios. La identidad canónica del sistema es el username.
- El **Server Service** es dueño de servidores, canales, membresías, roles y permisos locales (`view_channels`, `send_messages`, `manage_messages`, entre otros). Su `ARCHITECTURE.md` registra que la aclaración del corrector es que el Gateway conserva el proxy WebSocket hacia Messaging durante toda la conexión, y exige acordar cómo Messaging verifica membresía y permisos, justificando en un ADR cualquier llamada síncrona.

Quedaban abiertas estas decisiones: cómo se autentica el handshake del WebSocket, cómo se sirve el historial, cómo se validan permisos de canal, cómo se propaga un mensaje entre instancias de Messaging y cómo se garantiza la reconexión sin perder mensajes.

## Decisión

### 1. WebSocket a través del Gateway

El cliente se conecta a `wss://<gateway>/api/v1/ws`. El Gateway agrega una ruta hacia el Messaging Service que **no aplica rate limiting** (la conexión es de larga duración) y mantiene el proxy del upgrade durante toda la conexión. El historial y las operaciones REST futuras viven bajo `/api/v1/channels/**` y `/api/v1/conversations/**`, enrutadas también hacia Messaging.

### 2. Autenticación del handshake

El navegador no permite enviar headers `Authorization` en un WebSocket, así que el access token JWT viaja como parámetro de consulta: `GET /api/v1/ws?access_token=<JWT>` (el nombre `access_token` es el que reconoce Spring Security en el handshake).

- El Gateway valida el token en el handshake (Spring Security permite el parámetro de query) y el Messaging Service **también valida el JWT de forma independiente** (HS256, issuer, vigencia) con el secreto compartido, siguiendo el patrón de los demás servicios.
- La identidad es el claim `sub` del token (el username de la cuenta); nunca se confía en un username enviado en un frame.
- El servidor programa el cierre del socket con el `exp` del token. También comprueba
  periódicamente el `sid` en el Redis compartido con el Gateway para detectar revocaciones.
  El cliente puede renovar el token y reconectar. No se revalida cada frame.
- No se registran en logs la query string ni el token.

### 3. Protocolo de mensajes

Los frames son JSON con un campo discriminante `type`. El cliente envía `subscribe`, `unsubscribe`, `message.send`, `message.edit`, `message.delete`, `dm.send` y `ping`; el servidor emite `ready`, `subscribed`, `message.created`, `message.updated`, `message.deleted`, `ack`, `resync_required` y `error`.

- Cada comando de escritura incluye un `nonce` generado por el cliente. El par `(author_username, nonce)` es único en la base y funciona como clave de idempotencia ante reintentos y para reconciliar la UI optimista mediante `ack`.
- Los límites de contenido (no vacío, largo máximo) se validan en el adaptador con modelos Pydantic y en el dominio.

### 4. Historial por REST y reconexión por delta

El historial se expone por REST paginado con cursor: `GET /api/v1/channels/{channelId}/messages?before=<seq>&limit=<n>` (y `after` para catch-up). El contrato se documenta con OpenAPI 3.1 generado por FastAPI, como el resto del sistema (ADR-005).

El WebSocket solo transporta eventos en vivo y el delta de reconexión: `subscribe {channelId, afterSeq}` recupera los mensajes con `seq > afterSeq`. Si el delta supera un tope (por ejemplo 200 mensajes), el servidor responde `resync_required` y el cliente recarga por REST.

### 5. Persistencia y orden

La base propia de Messaging (PostgreSQL) guarda los mensajes en una tabla `messages` con:

- `seq BIGSERIAL` global y único, que funciona como cursor de historial y de reconexión;
- `scope_type` (`channel` o `dm`) y `scope_id` (UUID del canal o de la conversación), que permiten reutilizar la tabla para DMs sin romper el esquema;
- borrado lógico (`deleted_at`, `deleted_by`) para poder propagar la eliminación como evento y conservar el registro para moderación;
- `edited_at` para marcar ediciones.

No hay foreign keys hacia datos de otros servicios (ADR-002). El `seq` global hace que el orden cronológico sea el orden de inserción sin coordinación entre instancias.

### 6. Propagación entre instancias con RabbitMQ

Cada instancia de Messaging solo conoce los sockets que atiende. Cuando se persiste un mensaje
de canal, se publica un evento al exchange **direct durable** (`messaging.events.v2`) con el
UUID del canal como routing key. Para DMs se usa la clave por usuario definida en el
[ADR-014](ADR-014_Routing_Dirigido_DMs.md). Cada instancia declara una **cola exclusiva
auto-delete** y la bindea dinámicamente a los canales que necesita: el primer socket local
que se suscribe o vigila un canal crea el binding y el último lo elimina.

- El exchange direct permite que RabbitMQ descarte el evento para una instancia que no tiene ningún socket interesado, sin que esa instancia lo deserialice ni lo filtre. No alcanza con una cola por canal compartida: cada instancia necesita su propia copia para sus sockets.
- Los canales observados (`watch`) también crean bindings porque `channel.activity` alimenta los indicadores de no leídos. El filtrado es por instancia; un canal abierto en otra instancia no llega a esta.
- La suscripción crea el binding antes de registrar la conexión local y de consultar el delta de `afterSeq`, para no perder eventos entre la autorización y el snapshot. Una suscripción que no puede crear su binding responde `internal_error` y no queda a medias.
- La publicación es best-effort y se hace con `mandatory=False`: si ningún binding coincide,
  el evento se descarta del camino en vivo, pero la fila ya está en PostgreSQL. La recuperación
  por cursor o recarga REST y sus límites se describen en el
  [ADR-013](ADR-013_Sin_Outbox_Eventos_Mensajeria.md).
- Los consumidores son idempotentes: entregar dos veces el mismo evento no genera duplicados visibles (el cliente deduplica por `id`/`seq`).
- El exchange se renombró a `messaging.events.v2` porque RabbitMQ no permite cambiar el tipo de un exchange durable existente. La binding por defecto que declara el subscriber con routing key vacía es inocua: el publisher siempre publica con el UUID del canal.

### 7. Autorización síncrona contra Server Service

Messaging no duplica el modelo de permisos. Agrega en Server Service un endpoint interno:

```text
GET /internal/servers/channels/{channelId}/authorization?username={username}
Authorization: Internal <INTERNAL_SERVICE_SECRET>
```

que devuelve si el canal existe, su servidor y su tipo, y la lista de permisos efectivos del usuario, reutilizando la evaluación de permisos existente (el propietario y quien tiene `administrator` pasan cualquier chequeo). El acceso está protegido por un secreto compartido con el mismo patrón del `InternalIdentityController` de User Service (comparación en tiempo constante).

Messaging consulta este endpoint al suscribirse a un canal (`view_channels`) y en cada operación de escritura (`send_messages`; `manage_messages` para eliminar mensajes ajenos). Los canales de voz no aceptan mensajes.

Se acepta una llamada síncrona porque la autorización de una operación de usuario requiere decisión inmediata y el dueño del dato y de la regla es Server Service; una réplica local por eventos duplicaría lógica de autorización y agregaría consistencia eventual difícil de auditar. Inicialmente no hay caché: la corrección prima sobre la latencia y el volumen del proyecto lo permite. Incorporar una caché de TTL corto es una mejora posterior que no cambia el contrato.

### 8. Alcance incremental

1. **Primera entrega (obligatorias):** conexión, envío en canales de texto, historial y reconexión.
2. **Segunda entrega (optativas):** editar y eliminar mensajes, incluida la eliminación por moderación.
3. **Tercera entrega (optativas):** DMs con creación de conversación al primer mensaje y routing dirigido por username; el bloqueo de usuarios queda fuera de esta entrega. El detalle está en el [ADR-014](ADR-014_Routing_Dirigido_DMs.md).
4. Menciones, adjuntos, reacciones y búsqueda quedan fuera de este ADR; el modelo (`scope_type`/`scope_id`) no las bloquea.

## Consecuencias

### Positivas

- La autorización queda en un único dueño (Server Service) y Messaging no replica reglas de permisos.
- El `seq` global y el delta por WebSocket permiten reconexión sin pérdida de mensajes sin necesidad de outbox transaccional.
- El protocolo JSON propio no obliga a STOMP ni a un broker interno, y es natural para el servicio en Python.
- La tabla con `scope_type` habilita DMs sin migración disruptiva.
- El routing por canal en RabbitMQ permite escalar Messaging horizontalmente, como pide ADR-004: agregar instancias no hace que todas reciban y procesen todos los mensajes.
- Una instancia solo recibe eventos de canales que algún socket local necesita; se ahorra red, deserialización y filtrado en las demás instancias.

### Negativas

- Cada suscripción y escritura agrega una llamada HTTP a Server Service; una caída de Server Service bloquea la mensajería de canales (se responde `error`, no se escribe sin autorización).
- Los bindings dinámicos agregan operaciones AMQP al entrar y salir conexiones; hay que monitorear su cantidad y sus fallos.
- Como `watch` incluye todos los canales visibles del usuario, una instancia puede terminar bindeada a muchos canales. El ahorro es por instancia, no solo por canal abierto.
- Cambiar el tipo de exchange obligó a renombrarlo a `messaging.events.v2`; durante un despliegue mixto las instancias viejas no reciben los eventos nuevos en vivo (se recuperan por historial).
- El token en query string puede filtrarse en logs o historiales si no se cuida; se mitiga con WSS, no loguear la query y tokens de vida corta.
- La consistencia de permisos depende de la llamada en el momento; una revocación no expulsa sockets ya suscritos (el próximo envío vuelve a chequear).
- El borrado es lógico: el historial REST filtra los borrados, pero la base conserva el contenido.
- La entrega en vivo es best-effort y puede incluir duplicados. El cliente debe aplicar
  de forma idempotente las altas, ediciones y bajas de cada mensaje.

## Alternativas consideradas

- **STOMP sobre WebSocket:** descartada. Aporta semántica de suscripción estándar, pero no hay soporte natural en el stack Python/FastAPI y agrega complejidad para un protocolo que el equipo puede definir de forma explícita.
- **Token en subprotocolo (`Sec-WebSocket-Protocol`) o ticket efímero por REST:** descartadas por ahora. Evitan el token en la URL, pero requieren filtros propios en el Gateway o un endpoint extra; el query string es la opción más simple y puede migrarse después sin cambiar el resto del protocolo.
- **Historial por WebSocket:** descartado. La paginación encaja mejor en REST/OpenAPI, es más simple de cachear y testear, y deja al WebSocket enfocado en tiempo real.
- **Proyección local de membresías y permisos por eventos:** descartada. Evita la llamada síncrona, pero duplica lógica que pertenece a Server Service y exige definir vigencia, revocación y orden de eventos sin un requisito que lo justifique.
- **Outbox transaccional para la publicación de eventos:** descartado por ahora. Se evaluará
  si aparece un consumidor que no pueda resincronizar o si se exige publicación durable.
  El análisis completo está en el [ADR-013](ADR-013_Sin_Outbox_Eventos_Mensajeria.md).
- **Exchange fanout para todas las instancias:** descartado. Es más simple, pero obliga a cada instancia a recibir y filtrar eventos de canales que ningún socket local usa. El costo crece con la cantidad de instancias y canales.
- **Cola por conexión:** descartada. Aísla cada socket, pero duplica el evento por cada conexión interesada en el mismo canal y exige consumidores dinámicos; el fan-out en memoria dentro de cada instancia es más barato.
- **Redis Pub/Sub para propagar entre instancias:** descartado. ADR-004 ya fijó RabbitMQ para ese rol y Redis está reservado a estado temporal.
