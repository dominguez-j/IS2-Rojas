# ADR-015 — Notificaciones en tiempo real agrupadas por origen

**Estado:** Propuesto

## Contexto

El cliente necesita avisos para volver a consultar recursos cuyo estado conserva otro servicio.
Un aviso perdido se recupera con la siguiente consulta. El volumen por tipo puede ser bajo al
principio y concentrarse en algunos grupos a medida que crece el uso.

## Decisión

- Usar un exchange `topic` por origen y una cola de entrada compartida por par origen y grupo.
  La clave tiene la forma `<origen>.<grupo>.<tipo>.v<versión-mayor>`. El enlace de la cola fija
  origen, grupo y versión y deja libre el segmento del tipo.
- El caso habitual es agregar un aviso a un grupo existente. Se conserva la agrupación estable
  para mantener barato ese camino. Aceptamos coordinar un cambio de clave con el productor si,
  excepcionalmente, la latencia afecta la usabilidad y escalar el consumo del grupo resulta
  insuficiente. La edad de la cola, la duración del manejador y la latencia de publicación
  guían esa decisión.
- El manejador convierte el evento en una invalidación y publica por destino en el exchange
  `direct` de audiencia. Cada instancia WebSocket conserva su cola exclusiva y sus enlaces por
  usuario, canal y servidor. La pertenencia a un grupo de entrada solo afecta el consumo de
  eventos de origen.
- Los avisos se entregan en modalidad best-effort. Se registran y contabilizan los descartes por
  origen, grupo, tipo, versión y motivo, sin registrar el cuerpo. Para este flujo se descarta la
  entrega sin reintentar, mediante `ack` si ya se recibió del broker. La política es sin DLQ ni
  DLX. La purga durable de canales conserva su tratamiento propio.

## Despacho local de audiencias

La publicación AMQP identifica el destino; el despacho local selecciona sockets después
de validar el contrato y la clave. Usar un template method para la selección y el envío,
y una factory por audiencia. Las políticas concretas solo definen el predicado de selección.

Para canales, el aviso incorpora `audience.delivery`: `subscribers` entrega a suscritos,
`observers` a observadores sin suscripción y `all` a la unión, una sola vez por socket.
El modo predeterminado es `all`. Los intereses pueden coexistir y no representan una
comprobación de qué pantalla está abierta. No se agregan bindings por modo.

Usuarios y servidores utilizan la misma plantilla con sus políticas actuales: todas las
conexiones del usuario y observadores del servidor. Sus modos adicionales se definirán
cuando exista un contrato para registrar esos intereses desde el cliente.

La selección se toma bajo el lock del registro usando vistas inmutables. El envío ocurre
fuera del lock y reutiliza la limpieza existente de sockets fallidos. La unión deduplica
solo una entrega; no implementa inbox ni elimina duplicados entre entregas AMQP distintas.
El [plan de la etapa 4](../plans/implementacion-notificaciones-tiempo-real.md#42-template-method-y-factories)
detalla las factories y el contrato de canal.

## Segmentación por despliegue

La misma imagen puede consumir todos los grupos registrados o limitarse a un subconjunto.
La configuración se lee al arrancar y se aplica al registrar los consumidores.

| Variable propuesta | Semántica |
|---|---|
| `SEGMENTED_EVENT_HANDLING` | Con `false` (predeterminado), consume todos los grupos de avisos registrados. Con `true`, aplica la lista de grupos. |
| `EVENT_HANDLING_GROUPS` | Lista JSON de pares `origen.grupo`. Por ejemplo, `["users.profile"]` dedica el despliegue a ese grupo. Una lista vacía explícita con el modo segmentado permite un despliegue que solo atiende WebSockets respecto de este flujo. |

Se prefiere una lista a una variable booleana por grupo para incorporar grupos sin crear otra
variable de entorno. Con el modo segmentado activo, la lista es obligatoria y un grupo
desconocido hace fallar el arranque. La segmentación controla qué colas consume la instancia.
Los nombres de cola y enlaces pertenecen al grupo y son los mismos para todas sus réplicas.
La configuración no debe quitar enlaces ni borrar colas compartidas.

Para dedicar un grupo, arrancar primero el despliegue dedicado y comprobar que consume su cola.
Luego configurar el despliegue general con una lista que cubra los grupos restantes. El
solapamiento breve de consumidores en **la misma cola** reparte entregas. Para revertir, volver
a habilitar el grupo en el despliegue general antes de retirar el dedicado. Verificar que cada
grupo activo conserve al menos un consumidor. El consumo de purga y las colas de audiencia
quedan fuera de este filtro.

## Contrato y orden de despliegue

El [contrato AsyncAPI propuesto](../asyncapi/realtime-notifications.yaml) describe el primer
ejemplo de entrada AMQP y su aviso WebSocket. Para agregar un tipo, actualizar el contrato y
desplegar su manejador en **todas las réplicas elegibles** antes de habilitar su publicación.
El comodín por tipo puede enrutar el evento desde la primera publicación. Si una réplica
recibe un tipo o versión desconocidos, lo contabiliza y lo descarta.

La [topología y los planes de migración](../realtime-notifications.md) detallan el corte de
grupos y versiones incompatibles.
