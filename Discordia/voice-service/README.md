# voice-service

Microservicio de **canales de voz** de Discordia (Java 21 + Spring Boot 4 + LiveKit Cloud), según
ADR-004 y ADR-006.

El audio no pasa por este servicio: viaja entre los clientes y LiveKit. El voice-service solo decide
**quién puede entrar a qué sala** y **quién está conectado**:

- Cada canal de voz es una sala de LiveKit llamada `{serverId}:{channelId}`.
- Cada llamada privada 1:1 usa la sala `dm:{conversationId}` de su conversación directa.
- Para entrar, el cliente pide un token. El servicio verifica con server-service, usando el token
  del propio usuario, que sea miembro del servidor y que el canal sea de voz.
- Los participantes conectados se consultan a LiveKit.

No tiene base de datos: el estado de las salas lo guarda LiveKit. El tráfico entra por el API
Gateway (`/api/v1/voice/**`).

## API

| Método | Ruta | Descripción |
|---|---|---|
| `POST` | `/api/v1/voice/servers/{serverId}/channels/{channelId}/token` | `{url, token}` para conectarse a la sala del canal. 403 si no es miembro, 404 si el canal no es de voz del servidor. |
| `GET` | `/api/v1/voice/servers/{serverId}/participants` | `{channels: [{channelId, participants: [{username, muted, deafened, camera, screenSharing}]}]}` para cada canal de voz del servidor. `deafened` lo publica el cliente como atributo de LiveKit (`deafened: "true"`). |

### Llamadas privadas

Llamadas 1:1 de voz o video dentro de una conversación directa. Solo pueden iniciarlas y contestarlas
los dos participantes de la DM (se verifica con messaging-service, usando el token del propio usuario).
Antes de iniciar, Voice consulta la política de contacto de User Service; si hay un bloqueo en
cualquier dirección responde 403 (`blocked`). Cada cambio de estado se avisa a los dos participantes:
voice publica
`voice.calls.call-updated.v1` en LavinMQ y messaging-service lo reenvía a su websocket como frame
`call-refresh` (ADR-015 de messaging). Al recibirlo, el cliente consulta `GET /calls/current`. No hay
polling periódico.

| Método | Ruta | Descripción |
|---|---|---|
| `POST` | `/api/v1/voice/calls` | Body `{conversationId, video}`. Responde 201 con `{call, url, token}`: el que llama entra a la sala de inmediato y espera. Si ya está en esa llamada, la devuelve. 403 si alguna de las partes bloqueó a la otra, 404 si la conversación no existe o no participa, 409 (`busy`) si alguno ya está en otra llamada. |
| `GET` | `/api/v1/voice/calls/incoming` | `{items: [call]}` con las llamadas entrantes que todavía suenan. |
| `GET` | `/api/v1/voice/calls/current` | La llamada abierta del usuario, o 204 sin body si no tiene. |
| `GET` | `/api/v1/voice/calls/{callId}` | Estado de la llamada. 404 si no existe o el usuario no participa. |
| `POST` | `/api/v1/voice/calls/{callId}/accept` | Solo el destinatario, mientras suena. Responde `{call, url, token}`. |
| `POST` | `/api/v1/voice/calls/{callId}/reject` | Solo el destinatario, mientras suena. Responde `call`. |
| `POST` | `/api/v1/voice/calls/{callId}/end` | Cualquiera de los dos participantes. Idempotente. |

`call` tiene `callId`, `conversationId`, `caller`, `callee`, `status` (`RINGING`, `ACTIVE`,
`REJECTED`, `MISSED`, `ENDED`), `video` y `createdAt` (ISO-8601).

Una llamada que suena 30 s sin respuesta pasa a `MISSED` cuando alguien la consulta; no hay tarea de
fondo (el cliente consulta una vez al vencer el timbre). El estado vive en Redis
(`voice:call:{callId}` y `voice:call:user:{username}`): las llamadas abiertas caducan a las 12 h y las
terminadas quedan consultables 10 min. Cada cambio de estado es un compare-and-set atómico (script
Lua): si un accept y un end compiten, gana uno solo y el otro vuelve a leer.

### Aviso `voice.calls.call-updated.v1`

Exchange topic `voice.events` (configurable con `VOICE_EVENTS_EXCHANGE`), routing key
`voice.calls.call-updated.v1`, no persistente y best-effort:

```json
{
  "eventId": "uuid",
  "source": "voice",
  "type": "call-updated",
  "version": 1,
  "payload": {"callId": "uuid", "caller": "alice", "callee": "bob"}
}
```

El aviso no lleva el estado: el cliente lo consulta a este servicio, que vuelve a aplicar permisos.
Si se pierde, el cliente se recupera al reconectar el websocket o al volver a la app.

### Evento interno de push de llamada entrante

Voice publica `voice.push.call-ringing.v1` en el mismo exchange topic al
crear una llamada. El alta en Redis comprueba e indexa juntos a los dos
participantes. Solo el alta que gana esa operación puede emitir el evento.

El sobre conserva `source: voice`, `type: call-ringing` y `version: 1`. Su
`eventId` es el `callId` y se conserva al reintentar. El payload lleva
`callId`, `caller`, `recipient`, `video`, `occurredAt` y `expiresAt`. El
último campo coincide con el vencimiento del timbrado y acota el TTL AMQP.

Habilitar `VOICE_CALL_PUSH_ENABLED=true` junto con `VOICE_EVENTS_ENABLED=true`
cuando NS tenga su cola enlazada. Voice intenta la publicación persistente con
confirmación del broker y vuelve a probar una vez si falla y el timbrado
sigue vigente. NS deduplica por llamada y destino. Una caída entre el alta
en Redis y la publicación puede perder el push. La llamada sigue disponible
por el flujo WebSocket y por la consulta del cliente.

### Webhook de LiveKit y aviso `voice.rooms.participants-changed.v1`

LiveKit Cloud avisa a una sola URL, configurada una vez en el proyecto
(Settings → Webhooks): `POST https://<gateway>/api/v1/voice/livekit/webhook`. No lleva JWT de
usuario: el header `Authorization` es un JWT firmado con la API key y el secret del proyecto, con el
SHA-256 del cuerpo. Lo valida `WebhookReceiver` del SDK; una firma inválida responde 401.

Con `participant_joined`, `participant_left`, `participant_connection_aborted` o `room_finished` de
la sala de un canal de voz (`{serverId}:{channelId}`), y con `track_published` o `track_unpublished`
de una cámara o una pantalla compartida (el micrófono se publica al entrar y ya avisa
`participant_joined`), voice publica
`voice.rooms.participants-changed.v1` con `{"serverId": "uuid", "channelId": "uuid"}`. Messaging
avisa a quienes miran ese servidor y el front vuelve a pedir los participantes. Las salas `dm:…`
se ignoran. Silenciarse y ensordecerse no generan webhook: esos cambios se ven en el sondeo lento de respaldo.

### Variables de entorno de los avisos

| Variable | Predeterminado | Uso |
|---|---|---|
| `VOICE_EVENTS_ENABLED` | `false` | Con `true` publica los avisos. Apagado no usa el broker (el webhook se valida igual, pero no avisa). |
| `VOICE_CALL_PUSH_ENABLED` | `false` | Habilita el evento de inicio de timbrado para NS cuando los avisos de Voice están activos. |
| `RABBITMQ_URL` | `amqp://guest:guest@localhost:5672` | URL AMQP de LavinMQ (la misma que usan los demás servicios). |
| `VOICE_EVENTS_EXCHANGE` | `voice.events` | Exchange topic de origen. Messaging enlaza sus colas al mismo. |

Orden de despliegue: primero messaging con los grupos `voice.calls` y `voice.rooms`, después voice
con `VOICE_EVENTS_ENABLED=true`, y por último configurar la URL del webhook en LiveKit Cloud. Si voice
publica antes, el aviso no tiene cola y se descarta.

Probes: `GET /livez` y `GET /readyz`. Swagger UI en `/swagger-ui.html`.

## Arquitectura

```text
src/main/java/com/discordia/voice/
├── adapter/in/web/        # VoiceController, webhook de LiveKit, DTOs y manejo de errores
├── adapter/out/integration/
│   ├── ServerServiceClient       # membresía y canales (server-service)
│   ├── MessagingServiceClient    # participantes de las DM (messaging-service)
│   └── LiveKitVoiceRoomAdapter   # tokens y participantes (LiveKit)
├── adapter/out/persistence/
│   └── RedisPrivateCallStore     # estado de las llamadas privadas (Redis compartido)
├── adapter/out/messaging/
│   └── RabbitVoiceEventsPublisher  # avisos de llamadas y participantes (LavinMQ)
├── application/           # casos de uso: unirse a un canal y listar participantes
├── domain/                # modelo y excepciones
└── security/              # validación del JWT del gateway
```

## Setup local

```bash
cp .env.example .env
make run
```

Para probar audio en local se puede levantar LiveKit en modo desarrollo (`livekit-server --dev`,
que usa `devkey` / `secret` en `ws://localhost:7880`).

## Comandos

| Comando | Qué hace |
|---|---|
| `make run` | Ejecuta la app |
| `make test` | Tests con cobertura (JaCoCo, mínimo 70%) |
| `make lint` | Valida formato con Spotless |
| `make fmt` | Aplica el formato |
| `make build` | Empaqueta el jar |
| `make up` / `make down` | Levanta / baja el servicio con Docker Compose |

## Configuración

| Variable | Descripción |
|---|---|
| `SERVERS_SERVICE_URI` | URL base de server-service |
| `MESSAGING_SERVICE_URI` | URL base de messaging-service (conversaciones directas de las llamadas privadas) |
| `USERS_SERVICE_URI` | URL base de user-service (política de contacto y bloqueos) |
| `INTERNAL_SERVICE_SECRET` | Secreto compartido con User Service para `/internal/users/dm-policy` |
| `DISCORDIA_JWT_SECRET` | Secreto HS256 con el que el gateway firma los access tokens |
| `JWT_ISSUER` | Issuer esperado en los access tokens |
| `REDIS_URL` | Redis compartido con el gateway para rechazar sesiones revocadas |
| `LIVEKIT_URL` | URL de LiveKit (`wss://<proyecto>.livekit.cloud`) |
| `LIVEKIT_API_KEY` / `LIVEKIT_API_SECRET` | Credenciales del proyecto de LiveKit Cloud |

En entornos desplegados los secretos provienen de Secret Manager. Nunca se debe commitear un `.env`
real.
