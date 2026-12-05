# ADR-013 — Entrega en vivo best-effort sin outbox transaccional

**Estado:** Propuesto

**Proyecto:** Discordia

## Contexto

El [ADR-011](ADR-011_Mensajeria_Tiempo_Real.md) definió la mensajería en tiempo real: los mensajes se persisten en PostgreSQL y se propagan entre instancias de Messaging mediante un exchange de RabbitMQ. Quedó abierta la pregunta de si los eventos `message.created`, `message.updated` y `message.deleted` deberían publicarse a través de un outbox transaccional para no perderlos cuando RabbitMQ no está disponible.

Las decisiones y restricciones que condicionan la respuesta son:

- El [ADR-002](../../../docs/adr/ADR-002_Propiedad_de_Datos_Discordia.md) asigna los mensajes y su historial a Messaging Service. La base `messages` es la fuente de verdad del dominio.
- El [ADR-004](../../../docs/adr/ADR-004_Arquitectura_del_proyecto.md) fija RabbitMQ para la comunicación asíncrona y para la propagación de eventos entre instancias de Messaging.
- El [ADR-011](ADR-011_Mensajeria_Tiempo_Real.md) establece que cada mensaje tiene un `seq` global y que el cliente se recupera con `afterSeq` por WebSocket o con el historial REST. Si el delta supera `RESYNC_LIMIT`, el servidor responde `resync_required`.
- Los eventos `message.*` son notificaciones de un estado que ya fue persistido, no el estado en sí. Incluyen `id` y `seq`, y los clientes deduplican por `id`.
- Server Service sí usa outbox transaccional para `channel.deleted`, porque ese evento dispara la purga de mensajes de otro servicio y no puede reconstruirse desde la base de Messaging. Ver [`server-service/docs/CHANNEL-DELETED-EVENT.md`](../../../server-service/docs/CHANNEL-DELETED-EVENT.md).

## Decisión

### 1. No se implementa outbox para los eventos `message.*`

El flujo de escritura sigue siendo:

1. validar y autorizar;
2. persistir el mensaje en PostgreSQL;
3. publicar el evento en el exchange de mensajes, de forma best-effort;
4. responder `ack` al autor.

Si la publicación falla, se registra una advertencia y la operación continúa. El mensaje ya está persistido y el `ack` no depende del éxito de la publicación. El `ack` confirma la persistencia, no la entrega en vivo a otros clientes.

La publicación usa `mandatory=False`: si ningún binding matchea porque ninguna instancia tiene interés local en el canal, RabbitMQ descarta el evento del camino en vivo en vez de devolverlo o levantarlo como error. El mensaje sigue disponible en PostgreSQL.

### 2. PostgreSQL y `seq` son el contrato de recuperación

La entrega en vivo es best-effort. La garantía fuerte es que el mensaje quedó en PostgreSQL y que cualquier cliente puede reconstruir lo que le falta:

- cada evento incluye `id` y `seq`;
- el cliente deduplica las altas por `id` y aplica ediciones y borrados sobre ese mensaje;
- al reconectar envía `subscribe {channelId, afterSeq}`;
- si el delta es demasiado grande, recibe `resync_required` y recarga por REST;
- el historial REST sigue disponible aunque RabbitMQ esté caído.

El delta consulta el estado actual de las filas de canal con `seq > afterSeq`, incluidos los
borrados lógicos. Una edición o un borrado conserva el `seq` del alta, por lo que un cambio sobre
un mensaje anterior al cursor requiere volver a consultar y reemplazar el tramo afectado del
historial. En DMs se usa REST. Como la secuencia se comparte entre ámbitos y puede tener huecos,
un salto numérico no permite inferir que se perdió un evento. Si el cursor avanzó más allá de un
evento perdido, el delta tampoco recupera ese mensaje.

### 3. El outbox se reserva para eventos que cambian estado de otro servicio

`channel.deleted` es un evento de dominio que provoca una purga y no puede recuperarse desde la base de Messaging, así que Server Service lo escribe en su outbox dentro de la misma transacción que la baja. Los eventos `message.*` no tienen ese problema: su efecto es avisar a clientes que ya pueden reconciliarse contra el historial.

Si en el futuro aparece un evento de Messaging que cambia estado de otro servicio y ese consumidor no puede resincronizar, la evaluación de outbox debe hacerse en el productor de ese estado, no como un mecanismo genérico para todo el intercambio de eventos.

### 4. Alcance de la garantía

No se promete exactly-once ni orden global en la entrega en vivo. La publicación es best-effort: un evento puede perderse si el proceso muere entre el commit y el publish, o si RabbitMQ no está disponible después de que el servicio arrancó. Si se publica, también puede reentregarse; el cliente deduplica por `id` y ordena por `seq`. En esos casos, el mensaje no se pierde: se recupera por historial o por `afterSeq`.

## Por qué no se usa outbox

### No resuelve la caída del broker para la entrega en vivo

Un outbox guarda la intención de publicar, pero no puede entregar eventos mientras RabbitMQ está caído. Durante la caída, ninguna instancia recibe los eventos. Cuando el broker vuelve, el outbox republica eventos que pueden llegar tarde, después de que el cliente ya se puso al día por historial o por `afterSeq`. El outbox mejora la probabilidad de publicar eventualmente, pero no mantiene disponible el camino en vivo ni evita que el cliente tenga que resincronizarse.

### El evento no es el estado

La fuente de verdad es la fila de `messages`. Perder un `message.created` no pierde el mensaje; perder un `message.updated` no pierde la edición; perder un `message.deleted` no resucita el mensaje en la base. El outbox agregaría un segundo registro de intención de publicación y un camino de consistencia adicional para un dato que ya es recuperable.

### Agrega costo en el camino caliente

El outbox suma una escritura adicional en la misma transacción y una espera de dispatch o polling antes de que el evento salga hacia el broker. La magnitud exacta depende de la implementación y de su intervalo de publicación; no se afirma una cifra sin medición. Lo relevante es que ese costo lo paga todos los mensajes, incluso cuando RabbitMQ está sano, mientras que el beneficio solo aparece en la ventana de fallo. La interfaz ya muestra el mensaje de forma optimista y el `seq` permite reconciliar, así que no se justifica penalizar el camino normal.

### Agrega complejidad operativa

Un outbox requiere tabla propia, publicador, reintentos, backoff, control de orden, deduplicación, limpieza y monitoreo. También hay que decidir qué hacer con eventos que quedan pendientes durante una caída prolongada y cómo evitar que un backlog se reprocese de forma desordenada. Esa complejidad se justifica para eventos que cambian estado de otro servicio; no para notificaciones efímeras que el cliente puede recuperar.

### El outbox tampoco garantiza la recepción

Aun con outbox, la entrega por WebSocket sigue siendo best-effort: el consumidor puede fallar después del `ack`, la instancia puede reiniciarse o el socket puede estar cerrado. El outbox garantiza, como mucho, la publicación al broker; no garantiza que un cliente conectado reciba el evento. La recuperación por `seq`/historial sigue siendo necesaria en cualquier caso.

## Consecuencias

### Positivas

- No se agrega una tabla, un worker ni un ciclo de reintentos para la publicación de mensajes.
- El camino en vivo no paga una espera adicional en todos los mensajes.
- La fuente de verdad sigue siendo PostgreSQL y el contrato de recuperación ya está implementado.
- No se reprocesan eventos viejos después de una caída del broker.
- La decisión es consistente con la naturaleza de `message.*`: son notificaciones, no estado.

### Negativas

- Existe una ventana entre el commit y el publish en la que un evento puede perderse.
- Si RabbitMQ se cae después del arranque, los clientes conectados pueden no ver un mensaje hasta reconectar o recargar el historial.
- No hay reintento automático ni garantía exactly-once para el evento en vivo.

## Alternativas consideradas

- **Outbox transaccional con polling:** descartado. Agrega una espera en todos los mensajes y complejidad operativa, y no resuelve la entrega en vivo durante la caída del broker. Se reconsiderará si aparece un consumidor que no pueda resincronizar.
- **Outbox con `LISTEN/NOTIFY` o dispatch inmediato:** descartado por ahora. Reduce la espera del polling, pero mantiene tabla, worker, reintentos y un camino de recuperación alternativo. Es la variante a evaluar si se exige publicación durable con baja latencia.
- **Publicar antes del commit:** descartado. Un evento podría referenciar un mensaje que todavía no es visible en la base y el cliente no podría recuperarlo por historial.
- **Cola durable por instancia:** descartada. No ayuda si el broker está caído y deja colas o eventos obsoletos que luego se reprocesan sin necesidad.
