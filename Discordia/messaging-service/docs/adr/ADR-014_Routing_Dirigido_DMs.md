# ADR-014 — Routing dirigido de mensajes directos

**Estado:** Propuesto

**Proyecto:** Discordia

## Contexto

La historia optativa **Enviar mensaje directo (DM)** pide conversaciones privadas entre dos
usuarios, creación de la conversación con el primer mensaje y entrega en tiempo real al
destinatario si está conectado. El [ADR-011](ADR-011_Mensajeria_Tiempo_Real.md) ya dejó preparado
`scope_type = 'dm'` en `messages` y definió el exchange direct `messaging.events.v2` con bindings
dinámicos por canal.

El corrector cuestionó que una instancia reciba eventos que ninguna de sus conexiones necesita.
Para canales eso ya se resolvió con bindings por canal. Para DMs faltaba decidir cómo evitar que
todas las instancias reciban todos los DMs. El bloqueo de usuarios se incorporó después con la
política de contacto de User Service; ver [ADR-020](ADR-020_Bloqueo_Usuarios_DMs.md).

## Decisión

### 1. Conversaciones y mensajes

- `dm_conversations` guarda el par ordenado de usernames y un id determinístico UUIDv5.
- El primer mensaje crea la conversación; dos envíos concurrentes calculan el mismo id y el índice
  único del par resuelve la carrera.
- Los mensajes siguen en `messages` con `scope_type = 'dm'` y `scope_id = conversation_id`.
- `conversation_read_states` guarda la posición de lectura de cada participante.
- La idempotencia sigue siendo por `(author_username, nonce)`. Un nonce reutilizado en otra
  conversación o ámbito devuelve `nonce_conflict`.

### 2. Routing por username, sin broadcast

Cada instancia mantiene un binding `dm.user.<username>` por cada usuario con al menos una conexión
WebSocket local. El primer interés crea el binding y el último lo elimina, con refcount por
instancia.

Al persistir un DM, el publisher publica **dos eventos dirigidos**:

```text
evento target=autor        → routing key dm.user.<autor>
evento target=destinatario → routing key dm.user.<destinatario>
```

El evento `dm.message.created` incluye `conversationId`, `participants` y `targetUsername`. El
consumer entrega solo a las conexiones locales del `targetUsername`.

Consecuencias del routing:

- Si el destinatario está desconectado, no existe binding para su username; RabbitMQ descarta esa
  copia con `mandatory=False` y el mensaje queda en PostgreSQL.
- Si ambos participantes están en la misma instancia, la cola recibe dos eventos dirigidos y cada
  usuario recibe exactamente uno.
- Varias conexiones del mismo usuario en una instancia comparten un único binding; el registry
  entrega a todos sus sockets.
- Varias instancias con conexiones del mismo usuario reciben la copia dirigida y cada una entrega
  a sus sockets locales.

No se agrega Redis ni un exchange nuevo. Se reutilizan el exchange direct, la cola exclusiva por
instancia y el patrón de bindings/refcount de los canales. La diferencia es que la routing key es
el username y se publica una copia por participante.

### 3. Edición y borrado

La edición y el borrado de DMs son operaciones del autor; no hay moderación en conversaciones
privadas.

- `dm.edit` valida el contenido, actualiza el mensaje y publica `dm.message.updated` dirigido a
  los dos participantes. Guardar el mismo contenido no marca `editedAt` ni vuelve a publicar.
- `dm.delete` hace un borrado lógico idempotente y publica `dm.message.deleted` dirigido a los dos
  participantes. Si el mensaje ya estaba borrado, no se vuelve a publicar.
- Ambos frames usan `messageId` y `nonce`; el `ack` incluye `conversationId`.
- El historial REST filtra los borrados y conserva `editedAt` en las ediciones.
- Los eventos de edición y borrado también usan `dm.user.<username>` y `targetUsername`, igual que
  el alta de un DM.

### 4. Política de contacto del destinatario

Messaging no es dueño de los usuarios (ADR-002). Antes de crear la conversación consulta la
política de contacto de User Service:

```text
GET {USER_SERVICE_URI}/internal/users/dm-policy?sender=<username>&recipient=<username>
Authorization: Internal <INTERNAL_SERVICE_SECRET>
→ {"recipientExists": true|false, "blocked": true|false}
```

- `recipientExists = false` → `recipient_not_found`.
- `blocked = true` → `blocked`; el bloqueo es bidireccional.
- User Service caído, 401 o respuesta inválida → `internal_error` (fail-closed).
- La misma política se aplica al preparar un adjunto de DM y al iniciar llamadas privadas.

### 5. Entrega best-effort

La publicación ocurre después de persistir y no hay outbox transaccional, según
[ADR-013](ADR-013_Sin_Outbox_Eventos_Mensajeria.md). Si una de las dos publicaciones falla, la
entrega en vivo queda parcial; el historial y el contador de no leídos permiten recuperar el
mensaje. Si falla el binding al conectar, la conexión sigue funcionando y la entrega en vivo de DMs
queda degradada hasta la próxima conexión.

### 6. REST

```text
GET /api/v1/conversations
GET /api/v1/conversations/{conversationId}/messages?before=<seq>&after=<seq>&limit=<n>
PUT /api/v1/conversations/{conversationId}/read-state
```

Solo los participantes pueden ver el historial o marcar lectura; el resto recibe
`conversation_not_found` con 404. El listado devuelve el otro participante, último mensaje,
`lastSeq`, `lastReadSeq`, `hasUnread` y `unreadCount`.

## Alternativas consideradas

- **Broadcast con `dm.broadcast`:** descartado. Todas las instancias reciben y deserializan todos
  los DMs, que es exactamente el costo que se quiere evitar.
- **Presencia en Redis (`username → cola`):** descartado por ahora. Evita bindings por usuario,
  pero agrega TTL, heartbeats, limpieza y carreras de presencia.
- **Topic exchange con una sola publicación `dm.<hashAutor>.<hashDest>`:** descartado por ahora.
  Ahorra una publicación, pero requiere otro exchange/cola, codificar los usernames y explicar peor
  el routing.
- **Binding por conversación:** descartado. La instancia del destinatario no conoce una
  conversación nueva sin una suscripción del cliente o un evento de control adicional.

## Consecuencias

### Positivas

- Ninguna instancia recibe DMs de usuarios que no tiene conectados.
- No se agrega infraestructura nueva; se reutiliza el exchange y los bindings existentes.
- El caso de múltiples dispositivos y el de ambos participantes en la misma instancia quedan
  cubiertos.
- El mensaje no se pierde si el destinatario está desconectado: queda en PostgreSQL.
- La edición y el borrado se propagan en vivo a ambos participantes sin agregar frames de canal.
- El bloqueo se agregó sin cambiar el routing ni el modelo de conversaciones.

### Negativas

- Se publican dos eventos por DM.
- Cada usuario conectado agrega un binding en su instancia; hay que monitorear su cantidad.
- Hay una llamada HTTP a User Service antes de crear la conversación.
- Si User Service no responde, el DM no se envía (fail-closed).
- El bloqueo impide también que quien bloqueó inicie el contacto, por decisión de seguridad.
