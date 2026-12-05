# ADR-017 — Revocación de sesiones en el WebSocket de Messaging

## Estado

Propuesto.

## Contexto

Messaging mantiene conexiones WebSocket de larga duración autenticadas con el access token que
emite el API Gateway. El token es HS256 e incluye el claim `sid`, que identifica la sesión. La
identidad canónica sigue siendo el `sub` (username); el `sid` es el dato que permite cerrar todas
las conexiones de una sesión revocada.

Hoy cada conexión lanza una tarea `_close_on_revocation` que cada 5 segundos consulta
`EXISTS auth:revoked-session:{sid}` en Redis. Eso son 17.280 comandos por conexión por día; con 20
conexiones abiertas son 345.600 comandos diarios, sin importar si hubo o no actividad. El patrón es
un poller constante, justo el que el
[ADR-014](../../../docs/adr/ADR-014_Sistema_de_indirect_self-polling.md) busca evitar. Además:

- el costo crece linealmente con la cantidad de pestañas y dispositivos;
- si Redis falla, la tarea cierra la conexión (fail-closed) y un problema de disponibilidad o de
  cuota de Redis se convierte en una caída de la mensajería;
- el poll corre en el servidor, así que no se frena cuando la pestaña queda en segundo plano.

El Gateway ya publica `auth.session.revoked.v1` cuando registra una revocación
([ADR-013](../../../docs/adr/ADR-013_Publicacion_logout.md)). El evento es una **pista**: la fuente
de verdad sigue siendo la clave `auth:revoked-session:{sid}` en Redis. Si el evento se pierde, el
chequeo del handshake y el fallback lo recuperan.

> **Nota de consistencia.** El ADR-013 describe el evento sobre un exchange `direct`. La
> implementación vigente del Gateway declara `auth.session.revoked.v1` como **fanout**
> (`SessionRevocationConfiguration.java`). Este ADR adopta la implementación vigente y recomienda
> alinear el texto del ADR-013 (o documentar la diferencia) antes de aprobar.

## Decisión

### 1. El evento de revocación es el mecanismo principal

Messaging consume `auth.session.revoked.v1` desde LavinMQ. Al recibir un evento, cierra todas las
conexiones locales cuyo `sid` coincida, con código **4401** y motivo `session revoked`. El cliente
ya interpreta 4401 como “renovar sesión”: intenta refresh y, si falla, cierra la sesión
(`MessagingSocket.ts`).

### 2. Una cola exclusiva por instancia

Cada instancia declara una cola `exclusive` y `auto-delete` llamada
`messaging.instance.session-revoked.<uuid>` y la bindea al exchange fanout.
MS genera el UUID al preparar la declaración. El nombre distingue esta cola
de `messaging.instance.events.<uuid>`, usada para la entrega local de eventos.
Así:

- todas las réplicas reciben una copia del evento;
- cada una cierra **sus** sockets;
- al apagarse la instancia, la cola desaparece y no quedan colas huérfanas.

Es una excepción deliberada al “cola compartida” del ADR-014: allí el trabajo es global y cualquier
réplica puede hacerlo; acá el trabajo es local y distinto por réplica. Una cola compartida haría
que solo **una** instancia reciba el evento y las demás dejaran sus sockets abiertos.

### 3. Índice `sid → sockets` y cierre idempotente

`ConnectionRegistry` incorpora el `session_id` a cada conexión y un índice `sid → sockets`.
`revoke_session(sid)` copia los sockets bajo lock, los cierra fuera del lock y devuelve cuántos
cerró. Cerrar un socket ya cerrado se ignora; un evento duplicado cierra cero sockets y no rompe.

### 4. Fallback batch

Queda un poller de reconciliación, pero **por proceso, no por conexión**: cada
`SESSION_REVOCATION_FALLBACK_SECONDS` (300 s por defecto) junta los `sid` locales y hace un
`MGET` por lotes a Redis. Es la red de seguridad para eventos perdidos por caída del broker,
desconexión de la instancia o falla de publicación.

- El camino por evento es el único mecanismo de revocación; el poll por conexión se eliminó una
  vez validado el rollout.
- `SESSION_REVOCATION_FALLBACK_SECONDS` debe ser mayor que cero.
- Si Redis falla durante el fallback, se registra el error y se sigue; los eventos siguen siendo
  la vía principal.

### 5. Handshake y expiración se mantienen

- Al conectar, el handshake sigue llamando a `verify_active`, que hace un `EXISTS` puntual. Es
  barato (una vez por conexión) y cubre reconexiones con tokens revocados.
- `_close_on_expiry` sigue cerrando la conexión cuando vence el access token.
- El evento no reemplaza la validación criptográfica ni la expiración; las complementa.

### 6. Contrato, ACK e idempotencia

Contrato JSON, snake_case, espejo del que consume Notifications:

```json
{
  "event_id": "uuid",
  "session_id": "uuid",
  "occurred_at": "2026-11-16T12:00:00Z"
}
```

- `ack` manual después de procesar.
- Contrato inválido: se registra y se descarta con `ack`.
- Error al cerrar o registry no disponible: `nack` con requeue y una espera corta, para no generar
  un loop de reintentos.
- Los duplicados son inocuos: el cierre es idempotente y no hay estado durable que reconciliar.

## Alcance

**Desaparece:** el `EXISTS` cada 5 s por conexión.

**Se mantiene en Messaging:**

- `EXISTS` en el handshake (una vez por conexión);
- `MGET` del fallback (una vez cada 5 min por proceso);
- `EXISTS` por request REST en `verify_active` (no lo cambia este ADR);
- `MGET`/`SET`/`INCR` de la caché de autorización de canales (ADR-016).

**Fuera de alcance:** el polling de Voice, el rate limiter del Gateway, el TTL de los access
tokens y la eliminación del chequeo duplicado por request en los servicios.

## Consecuencias

### Positivas

- Los comandos de revocación pasan de 17.280 por conexión/día a ~0; 20 conexiones pasan de 345.600
  a ~0, con solo ~288 `MGET` por proceso/día del fallback.
- La revocación deja de depender del intervalo: se propaga en milisegundos en vez de hasta 5 s.
- El cierre de sockets se desacopla del Redis del Gateway y del costo por conexión.
- Escala con la cantidad de conexiones y de réplicas sin agregar comandos.
- Se alinea con ADR-013 (evento de logout) y ADR-014 (poller como fallback, no como mecanismo
  principal).
- No deja colas huérfanas (exclusive/auto-delete).

### Negativas

- Dependencia operativa de LavinMQ para la revocación inmediata. Si el broker cae, el fallback
  tarda hasta 5 min.
- Más código y más tests (consumer, índice, fallback, multi-réplica).
- Si el Gateway no puede publicar el evento (falla de publicación), la clave queda en Redis pero
  el cierre depende del fallback.
- Si la instancia está desconectada del broker, pierde eventos; el fallback y el handshake cubren.
- El fallback es una ventana de inconsistencia acotada, no cero.

### Neutras

- Los eventos duplicados no tienen efecto.
- El cliente no cambia: 4401 → refresh → si falla, sign out.
- No hay estado durable que recuperar tras un reinicio: los sockets mueren con el proceso y el
  handshake revalida las conexiones nuevas.

## Alternativas consideradas

- **Mantener el poll de 5 s:** costo lineal por conexión, fail-closed y patrón de polling constante
  que ADR-014 busca evitar.
- **Subir el intervalo a 30/60/300 s:** simple, pero alarga la ventana de revocación y sigue
  haciendo polling por conexión.
- **Lista local en memoria sin sincronización:** pierde eventos y no resiste reinicios ni caídas
  del broker; descartada por ADR-014.
- **Redis Pub/Sub:** ADR-004 reserva RabbitMQ para la comunicación asíncrona y Redis para estado
  temporal.
- **Reducir el TTL del access token a 5 min:** complementa, pero no da revocación inmediata y
  fuerza reconexiones del WebSocket cada 5 min.

## Diagrama

```mermaid
flowchart LR
    G[Gateway] -->|auth.session.revoked.v1| X{{fanout}}
    X --> QA[cola efímera instancia A]
    X --> QB[cola efímera instancia B]
    QA --> RA[Registry A<br/>cierra sockets del sid]
    QB --> RB[Registry B<br/>cierra sockets del sid]
    RA -.->|fallback cada 300 s| R[(Redis)]
    RB -.->|fallback cada 300 s| R
```
