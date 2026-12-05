# Entrega de `email.send.v1`

Este documento describe el comportamiento previsto por el código para el correo de recuperación
de contraseña. Cada tipo de notificación futuro debe definir su propia ventana de validez y política
de reintentos. La cola de entrada y el routing key que usa el productor no cambiaron.
El contrato versionado está en [asyncapi.yaml](asyncapi.yaml). Como el consumidor recibe bytes
para decidir el descarte de contratos inválidos, este archivo es la fuente de verdad del esquema; la
generación automática de FastStream no refleja el payload en este caso.

## Identificadores

| Identificador | Quién lo crea | Cuándo cambia | Uso |
|---|---|---|---|
| `message_id` del payload | Productor | Nueva solicitud de correo | Clave única del inbox; es el mismo en todos los reintentos y redeliveries. |
| `correlation_id` del payload v1 | Productor | Cambia si cambia el username | Contiene el username normalizado, por una decisión previa del contrato. El adaptador lo convierte a `username` en la aplicación. No es un ID de solicitud. |
| `correlation_id` de AMQP | Productor, si lo informa | Nueva operación distribuida | Traza entre servicios. El consumidor conserva esta propiedad al publicar una copia en retry. FastStream puede generar un valor si falta; ese valor no reconstruye una traza anterior. |
| `delivery_id` de PostgreSQL | Servicio de notificaciones | Nunca para un mismo `message_id` | Identificador interno de la fila. |

Ejemplo: si una persona solicita dos correos, se generan dos `message_id` distintos, aunque el
username sea el mismo. Una redelivery de uno de esos comandos conserva su `message_id` y no debe
enviar otro correo si su fila está en `SENT`. En una futura versión del contrato conviene llamar
`username` al campo del usuario y reservar `correlation_id` para una traza por solicitud; hacerlo
en v1 rompería al productor actual.

El productor debe generar `message_id` una sola vez al crear el comando y conservarlo en su
outbox y en cada publicación repetida. Si crea un UUID nuevo al reintentar publicar el mismo
comando, la deduplicación no podrá reconocerlo.

El `OutboxIntegrationEventAdapter` de User Service recibido como referencia usa el UUID de su
fila de outbox para `message_id`, el `Username.value()` para `correlation_id`, `Instant.toString()`
para `expires_at` y publica el payload con la routing key configurada. El contrato v1 de este
servicio acepta esos campos sin una migración del inbox. La routing key del productor debe ser
`email.send.v1` y su exchange `notifications.commands`; el nombre interno de evento
`PasswordRecoveryEmailRequested.v1` no viaja en el JSON que valida este consumidor. La
idempotencia supone que cada republicación de **la misma fila** conserva el mismo payload.
El outbox contiene temporalmente la URL con el token: proteger y eliminar ese dato según su
vencimiento y política de retención.

## Estados del inbox

La tabla `email_deliveries` guarda el estado de la entrega, no el estado físico del mensaje dentro
del broker AMQP. La restricción `UNIQUE(message_id)` y el `UPSERT` atómico son la barrera contra dos
consumidores que intenten tomar el mismo comando.

| Estado | Significado | Siguiente acción |
|---|---|---|
| `SENDING` | Un intento tiene el lease del inbox y puede llamar a SMTP. `attempts` indica cuál. | Guardar `SENT`, `EXPIRED`, `RETRY_PENDING` o `FAILED`. Si el proceso muere, otro consumidor puede reclamarlo cuando venza `lease_until`. |
| `RETRY_PENDING` | Falló un intento y se confirmó una copia persistente en una cola de espera. | La copia vuelve a la cola principal cuando vence el TTL y reclama un nuevo intento, nunca antes de `retry_after`. |
| `SENT` | SMTP aceptó el mensaje y se guardó el resultado. | Terminal: un duplicado se confirma sin reenviar. |
| `EXPIRED` | La ventana de envío terminó antes de iniciar SMTP. | Terminal: confirmar sin enviar. |
| `FAILED` | Error permanente o intentos agotados. | Terminal: registrar el resultado y confirmar el mensaje sin conservar una copia en el broker. |

`attempts` aumenta al obtener un nuevo lease. `retry_after` impide que un duplicado adelante un
reintento. Una entrega `SENDING` con lease vigente se considera
ocupada; el duplicado se mueve a la cola de espera de 1 minuto. Las actualizaciones de resultado
exigen `status='SENDING'` y el mismo número de intento; un intento viejo no puede sobrescribir uno
nuevo. El lease dura 60 segundos y el timeout SMTP configurado es de 10 segundos. Una operación
SMTP que tarde más de 60 segundos puede provocar otro intento y un duplicado; no se promete
exactamente una vez.

El lease es una **reserva temporal en PostgreSQL**, no un temporizador de Rabbit/LavinMQ. El
`UPSERT` atómico marca la fila `SENDING`, incrementa `attempts` y fija `lease_until = ahora +
60 s`. Otro consumidor que reciba el mismo `message_id` antes de ese instante obtiene `BUSY` y
no envía el correo. Si el dueño termina, guarda el resultado y libera el lease; si muere sin
guardar, la reserva vence y una redelivery puede reclamar un nuevo intento. El número de
`attempts` funciona como versión: un proceso viejo no puede guardar un resultado después de que
otro tomó el control. `retry_after` cumple otra función: fija cuándo puede empezar un retry
deliberado tras un fallo del proveedor. El TTL de la cola de retry mueve el mensaje; no controla
el lease de la base de datos.

## Política del correo de recuperación

El productor fija `expires_at` como vencimiento absoluto del enlace. Para un token que vence a
los 10 minutos, el servicio deja de iniciar envíos en `expires_at - 1 minuto`: una ventana de 9
minutos desde la emisión. Un mensaje vencido pasa a `EXPIRED`, incluso si antes estuvo esperando
un retry. Esta regla corresponde a `password-recovery` versión 1.

| Intento | Espera anterior | Error transitorio |
|---:|---:|---|
| 1 | Ninguna | Publicar copia persistente en retry de 60 s. |
| 2 | 60 s | Publicar copia en retry de 120 s. |
| 3 | 120 s | Publicar copia en retry de 240 s. |
| 4 | 240 s | Guardar `FAILED` y confirmar sin republicar. |

Los SMTP 5xx se clasifican como errores permanentes. Otros errores SMTP, timeouts y errores
desconocidos se tratan como transitorios hasta agotar la política. El envío efectivo puede ser
menos de cuatro veces si se alcanza el límite de tiempo. La política está codificada en
`application/retry_policy.py`; las colas correspondientes se crean en
`adapter/inbound/messaging/topology.py`.

## Secuencia de procesamiento

1. El productor publica el JSON en `notifications.commands` con routing key `email.send.v1`.
2. El adaptador valida el contrato v1. Si es inválido, registra el motivo sin cuerpo ni token y
   confirma el mensaje. No se crea fila de inbox.
3. El caso de uso reclama `message_id` en PostgreSQL. Si ya está terminal, confirma el mensaje.
   Si está ocupado, envía una copia a la cola de espera de 60 s antes de confirmar el original.
4. Con el lease adquirido, verifica el vencimiento y llama a SMTP.
5. En éxito guarda `SENT` y confirma el mensaje en LavinMQ. En error transitorio publica la copia
   en la cola TTL correspondiente, espera confirmación, guarda `RETRY_PENDING` y confirma el original.
6. En error permanente o intentos agotados guarda `FAILED` y confirma el original, sin DLQ.
   El TTL de retry devuelve las copias transitorias a la cola principal mediante el exchange
   existente `notifications.commands`, usado como DLX **solo por las colas de retry**.

La topología conserva las colas de retry declaradas como `quorum` y solicita
`x-dead-letter-strategy: at-least-once` y `x-overflow: reject-publish`. Los dos primeros
argumentos pertenecen al diseño para RabbitMQ y **no permiten prometer esa garantía en LavinMQ**.
Se conservan por compatibilidad futura, conforme a [ADR 0004](adr/0004-lavinmq-cloudamqp.md).
`reject-publish` sí existe en LavinMQ, pero no sustituye la estrategia anterior. Las publicaciones
internas usan mensajes persistentes, `mandatory` y publisher confirms. La
publicación precede al ack del original. Si falla PostgreSQL, LavinMQ o la publicación interna,
el consumidor aplica `nack(requeue=True)` para no confirmar un trabajo incompleto. Ese camino de
emergencia puede producir reentrega inmediata. Sin DLX en la cola principal, LavinMQ descarta
el mensaje al agotar su `x-delivery-limit: 5`; esta pérdida se acepta temporalmente conforme a
[ADR 0005](adr/0005-discard-terminal-email.md). Los retries
normales usan las colas TTL y no producen un loop inmediato.

Referencias operativas: [ADR 0004](adr/0004-lavinmq-cloudamqp.md),
[colas de LavinMQ](https://lavinmq.com/documentation/amqp-queues),
[dead-letter exchanges](https://lavinmq.com/documentation/dead-letter-exchange) y
[TTL](https://lavinmq.com/documentation/ttl).

Hay una ventana inevitable entre aceptar el correo en SMTP y guardar `SENT`: si el proceso muere
allí, el correo puede repetirse. También puede haber copias redundantes en retry si el proceso
muere entre publicar una copia y confirmar el original; el inbox evita que se envíen en paralelo,
pero no elimina la ventana de SMTP. Un proveedor de email con clave de idempotencia sería la
mejora para esa última garantía.

El valor guardado en `provider_message_id` para SMTP es el encabezado RFC `Message-ID` generado
por este servicio e incluido en el correo. SMTP no devuelve un identificador de entrega del
proveedor; ese campo no prueba que el destinatario recibió el mensaje.

## SQLAlchemy y seguridad SQL

`SqlAlchemyDeliveryRepository` usa expresiones `insert`, `update` y `select` con valores enlazados
como parámetros por el driver; el username y el correo no se concatenan al texto SQL. Esto es lo
que evita inyección SQL, y también podía lograrse con SQL parametrizado en `asyncpg`: usar un ORM
por sí solo no vuelve segura cualquier consulta. No interpolar entrada externa en `text()`, SQL
f-strings, nombres de tabla/columna ni en archivos de migración. Las migraciones SQL actuales son
archivos propios del repositorio y se ejecutan en orden de nombre al iniciar; aún no existe una
tabla de versiones de migración ni una prueba de integración contra PostgreSQL real.
