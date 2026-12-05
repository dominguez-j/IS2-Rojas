# ADR-016 — Caché de autorización de canales en Messaging

## Estado

Aceptado e implementado para la caché TTL y la invalidación por eventos.

## Contexto

Messaging consulta a Server Service en cada operación que necesita permisos de canal:
envío, edición, borrado, historial, suscripción y marcas de lectura. Server Service resuelve
roles, overrides por canal, silencios y palabras bloqueadas, con varias consultas a su base.

El [ADR-011](ADR-011_Mensajeria_Tiempo_Real.md) dejó la caché como mejora posterior y fijó
que Messaging no debe duplicar la lógica de autorización. La fuente de verdad sigue siendo el
endpoint interno de Server Service.

## Decisión

### 1. Caché read-through en Redis

`CachedChannelAccess` envuelve a `ServerChannelAccessClient` e implementa `ChannelAccessPort`.
Antes de llamar por HTTP consulta Redis; si hay una entrada vigente, la devuelve. Si no, llama a
Server Service y guarda el resultado.

Se cachea el resultado completo de `authorize` (canal, servidor, tipo, permisos y palabras
bloqueadas), no permisos sueltos. La primera entrega no cachea `list_visible_channels` ni la
autorización de observación de servidores: se usan menos y su invalidación es más amplia.

### 2. Redis compartido con prefijo propio

Se reutiliza el Redis del stack, con claves bajo `messaging:auth:`. No se crea otra base.
La caché es descartable: si Redis falla, Messaging sigue llamando a Server Service.

`CHANNEL_ACCESS_CACHE_REDIS_URL` permite apuntar la caché a una instancia o base de Redis
exclusiva. Si queda vacío se usa `REDIS_URL`. Es importante no reemplazar `REDIS_URL` por la
base de caché: Messaging también la usa para comprobar sesiones revocadas. En producción conviene
una instancia separada, porque compartir memoria y política de expulsión con sesiones revocadas,
refresh tokens y rate limiting puede expulsar claves críticas. Las bases lógicas de Redis no
aíslan memoria ni evicción.

### 3. TTL y ventana stale

- `CHANNEL_ACCESS_CACHE_TTL_SECONDS` (30 por defecto) define cuánto tiempo una entrada es fresca.
- `CHANNEL_ACCESS_CACHE_STALE_IF_ERROR_SECONDS` (300 por defecto) define cuánto tiempo se retiene
  una entrada vencida para usarla solo si Server Service no responde.
- La entrada se guarda con retención `TTL + ventana stale` y su `storedAt` decide si es fresca.
- Un error de Redis nunca falla la operación: se consulta directo a Server Service.
- Un error de Server Service con una entrada vencida dentro de la ventana se sirve como último
  recurso y se registra.
- Sin entrada y sin Server Service se propaga el error. Nunca se autoriza sin una resolución
  previa.

### 4. Revisiones para invalidar sin recorrer claves

Cada entrada guarda la revisión del canal y del usuario leídas antes de consultar a Server.
La caché mantiene contadores `messaging:auth:revision:channel:{id}` y
`messaging:auth:revision:user:{username}`. Cuando llega un evento de cambio, se incrementa el
contador correspondiente y las entradas viejas dejan de ser válidas sin necesidad de enumerarlas.

`CHANNEL_ACCESS_CACHE_REVISION_TTL_SECONDS` (86400 por defecto) acota la vida de esos contadores:
sin TTL se acumularían para siempre. Debe superar la retención de las entradas (`TTL + ventana
stale`) para que una revisión no expire mientras todavía existe una autorización guardada con el
valor anterior.

Esto también cubre la carrera entre una consulta y un evento: si el evento llega mientras se
está resolviendo la autorización, la entrada queda con una revisión vieja y se descarta en la
próxima lectura.

### 5. Invalidación por eventos

Server Service publica `server.authorization.changed.v1` en `server.events`. Messaging lo consume
desde la cola durable `messaging.authorization.changed.v1`, compartida por sus réplicas. Por cada
`channelId` incrementa la revisión del canal y por cada `username` incrementa la del usuario.

El evento es una pista, no una decisión de permisos. Si el consumidor no puede invalidar porque
Redis está caído, descarta el evento y el TTL acota la inconsistencia. Los duplicados solo
invalidan dos veces y son inocuos.

`channel.deleted.v1` también invalida la caché del canal antes de purgar sus mensajes, para que no
se puedan aceptar envíos a un canal borrado durante el TTL.

### 6. Single-flight

Cada réplica serializa las resoluciones concurrentes de la misma clave con un `asyncio.Lock`.
Así, cuando vence una entrada muy usada, no se disparan N llamadas simultáneas a Server Service.
Los locks viven en un LRU acotado (1024 por defecto) para que la cantidad de pares canal/usuario
no haga crecer la memoria sin límite. Si una clave se evicciona mientras se está usando, el peor
caso es una resolución duplicada.

## Consecuencias

### Positivas

- Menos carga sobre Server Service y su base, y menor latencia en el camino caliente.
- Si Redis falla, el sistema sigue funcionando contra Server Service.
- Si Server Service falla, una entrada reciente permite seguir operando dentro de una ventana
  acotada.
- La invalidación por eventos reduce la ventana de inconsistencia a la latencia del aviso.
- La invalidación por revisiones no necesita enumerar claves ni recorrer Redis.

### Negativas

- Una revocación de permisos puede tardar hasta el TTL en aplicarse si el evento se pierde.
- Un fallo de Redis durante la invalidación descarta el aviso; el TTL sigue siendo la red de
  seguridad.
- Un mensaje aceptado con una autorización cacheada que ya no era válida queda aceptado; no se
  compensa ni se borra después. Es la misma semántica puntual que ya tenía la mensajería.
- La caché agrega una dependencia operativa de Redis, aunque su fallo se degrada a la consulta
  directa.
- Un `stale allow` para operaciones destructivas tiene más impacto que para un envío. La
  primera entrega cachea todas las operaciones de canal; una entrega posterior puede usar un TTL
  más corto o bypass para moderación.

## Alternativas consideradas

- **Caché en memoria por réplica:** descartada para esta entrega. Con varias réplicas, cada una
  tendría su propia copia y necesitaría recibir todos los eventos de invalidación; Redis compartido
  da una sola vista y una sola invalidación.
- **Caché en PostgreSQL:** descartada. Cambiaría una consulta costosa por otra y no reduciría la
  carga de la base.
- **Actualizar la entrada con el evento en vez de invalidarla:** descartada. El evento no trae el
  resultado efectivo completo, que depende de roles, overrides, silencio y palabras bloqueadas.
- **Cachear para siempre:** descartada. El TTL es la red de seguridad ante eventos perdidos.
