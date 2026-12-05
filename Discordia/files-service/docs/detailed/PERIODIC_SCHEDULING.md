# Programación periódica y reclamos

Aplicación define cuándo reclamar y qué ejecutar. Los adaptadores implementan
`PeriodicScheduler` y `TaskExecutor`: reloj periódico, hilos y capacidad local.

## Programación y ciclo de vida

`PeriodicScheduler.schedule(Runnable, Duration)` exige al menos un milisegundo y
devuelve un registro cancelable. La primera ejecución queda disponible de inmediato;
las siguientes usan fixedDelay desde que termina el callback. No se solapa un mismo
registro. Cancelar impide futuros ciclos, sin interrumpir trabajo iniciado ni borrar tareas.

`FixedDelayScheduler` usa un platform thread compartido. Los callbacks terminan
tras reclamar/despachar; no esperan GCS, inspección ni broker. Una consulta lenta
puede retrasar otros callbacks; no hay puntualidad garantizada. RuntimeException se
registra con tipo seguro y permite otro ciclo, sin payload ni mensaje externo.

| Caso de uso | Inicial | Trabajo |
|---|---|---|
| Recuperación de señales por flujo | Al iniciar y cada 12 h | Recupera señales de tareas admitidas; el outbox despierta su publicador local |
| Recuperación de bajas sin tarea | Al iniciar y cada 12 h | Admite RECONCILE para obligaciones activas vencidas en tandas de hasta 100 |
| Recuperación de miniaturas faltantes | Ventanas de 15 min, opt-in; consulta de trabajo cada 1 s por defecto | Admite GENERATE_THUMBNAIL faltantes en páginas |

Los adaptadores de despacho conservan los registros de recuperación y los cierran
mediante PreDestroy. Si falla el segundo registro de reconciliación, se cancela
el primero. `MissingThumbnailRecoveryPoller` conserva su registro por separado.
AdapterService y ApplicationService solo delegan.

Un disparador común por instancia abre el ciclo al arrancar y cada 12 horas.
Da un turno a cada grupo habilitado con capacidad. Cada grupo reclama su ventana
en PostgreSQL una vez y conserva su corte al volver a la cola. Un turno toma
hasta 100 señales, una publicación de outbox o hasta 100 obligaciones de baja
sin tarea, según el grupo. Un grupo vuelve al final mientras tenga trabajo.
Si su ejecutor está ocupado, el scheduler cede el turno. El barrido de miniaturas
faltantes conserva su programación independiente.
Ver [ventanas, turnos y ejecutores del respaldo](DISPATCH_RECOVERY.md).

ConfigVault suministra períodos, leases y capacidad. SchedulingConfiguration crea
los ejecutores diferenciados; no hay binding de entorno fuera de los vaults.
El publicador compartido también funciona con validación deshabilitada.

## Señales internas de LavinMQ

Los exchanges de trabajo son directos y diferidos. Cada señal lleva el `task_id`
como payload y `message_id`. El consumidor reclama por esa identidad, hace ACK
después del cierre durable o del confirm de una entrega sucesora. Una tarea
terminal se confirma sin repetir su efecto. Las fallas de transporte y el límite
de entregas son independientes del presupuesto técnico de ejecución.

| Flujo | Exchange | Routing key | Cola durable |
|---|---|---|---|
| Validación | `bis.image.validation.work` | `image.validate.execute.v1` | `bis.image.validation.work.v1` |
| Miniaturas | `bis.thumbnail.work` | `thumbnail.generate.execute.v1` | `bis.thumbnail.work.v1` |
| Baja de avatar | `bis.avatar.deletion.work` | `avatar.delete.execute.v1` | `bis.avatar.deletion.work.v1` |
| Baja de emoji | `bis.emoji.deletion.work` | `emoji.delete.execute.v1` | `bis.emoji.deletion.work.v1` |
| Reconciliación | `bis.deletion.reconcile.work` | `deletion.reconcile.execute.v1` | `bis.deletion.reconcile.work.v1` |

Prefetch uno, timeout de consumidor de cinco minutos, límite de entregas 20 y
demora de reintento del broker entre uno y treinta segundos. La cola `.dlq`
conserva descartes y `.dead-observer` observa el agotamiento.

## Capacidad y despacho

`TaskExecutor.reserve()` toma permisos con tryAcquire, sin esperar. Su resultado
`Capacity` se usa así:

1. Abrir la reserva con try-with-resources; si es cero, no consultar PostgreSQL.
2. Reclamar hasta esa capacidad con owner estable, token y lease durable.
3. Rechazar un lote mayor a la capacidad antes de despachar.
4. Transferir un permiso por execute aceptado y cerrar la reserva.
5. Devolver permisos sobrantes, de reclamos fallidos o despachos rechazados.
6. Cada worker devuelve su permiso en finally, incluso ante error.

`BoundedTaskExecutor` comparte reserva, transferencia y cierre bajo un monitor
local que no abarca I/O externa. Cerrar Capacity repetidamente no duplica permisos.
Un fallo parcial no cancela trabajos aceptados; reclamos no despachados se recuperan
al vencer. El executor no espera capacidad después de reclamar.

Los ejecutores son independientes:

| Flujo | Hilos | Concurrencia inicial | Prefijo |
|---|---|---|---|
| Validación | Platform thread por tarea admitida | 8 | bis-validation- |
| Publicación | Virtual thread por tarea admitida | 2 | bis-outbox- |
| Bajas | Virtual thread por tarea admitida | 2 | bis-deletion- |
| Miniaturas | Virtual thread por tarea admitida | 2 | bis-thumbnail- |
| Recuperación de TN | Virtual thread por barrido admitido | 1 | bis-thumbnail-recovery- |

El semáforo limita una instancia, no es un bloqueo distribuido. PostgreSQL reparte
READY vencidas y RUNNING expiradas mediante SKIP LOCKED, token y lease. La
transacción de reclamo termina antes de operar externamente. Un token viejo no
consolida la base; no cancela cómputo ni peticiones en vuelo. Se toleran solapamientos
al vencer una reserva y se mantienen efectos idempotentes.

Validación renueva entre fases con token vigente; bajas renuevan antes de limpiar;
outbox no renueva. No hay heartbeat periódico durante llamadas externas.
Miniaturas renueva una única vez antes de consumir ImageKit, dejando cinco minutos
desde reloj de PostgreSQL. No vuelve a renovar al registrar intención de escritura.
El deadline de lectura HTTP usa un platform thread técnico separado.

MissingThumbnailRecoveryPoller conserva y cancela su registro por separado. La
recuperación solo reclama RECOVER_MISSING_THUMBNAILS; no comparte los permisos
del generador ni reclama GENERATE_THUMBNAIL. Las ventanas se calculan en UTC con
reloj PostgreSQL. Un reinicio puede retomar el barrido al vencer su lease y una
ventana completada conserva su identidad sin volver a ejecutar el recorrido.

## Recepción

Pub/Sub usa InstantiatingExecutorProvider con fábrica de virtual threads
bis-pubsub-consumer- y capacidad BIS_PUBSUB_CONCURRENCY. El Subscriber administra
ese executor y su cierre. El callback verifica y admite inbox/tarea, después hace
ACK; no procesa imágenes. El SDK mantiene sus propios hilos de transporte y
renovación. El presupuesto de mensajes es independiente del de workers.

Spring AMQP usa SimpleAsyncTaskExecutor con virtual threads habilitados. Cada
trabajo es un consumidor de larga duración, con prefijo bis-deletion-consumer-;
no hay un nuevo hilo por mensaje. Prefetch uno y ACK manual después de admisión.
El executor espera hasta 15 segundos al cerrar y solicita interrupción si hace falta.
No se cambian hilos de sockets ni heartbeats AMQP.

## Recuperación y apagado

Inbox y tarea de validación se admiten juntos. Una caída normal deja READY o una
RUNNING recuperable al vencer. LavinMQ reentrega en caso de desconexión; si se pierde la señal, el respaldo la recupera.
Bajas mantienen además recuperación focalizada de obligaciones ACTIVE cuyo
not_before llegó y carecen de DELETE/RECONCILE READY/RUNNING. No recorre buckets ni
reactiva EXHAUSTED. La validación agotada conserva su fallo. Para la publicación consultá el [ciclo del outbox](OUTBOX_POLLER.md).

Los propietarios cancelan registros con cancel(false). Un callback iniciado puede
alcanzar al executor; al cerrar, este devuelve capacidad cero o rechaza transferencias.
El executor deja de aceptar, espera hasta 15 segundos e interrumpe si sigue ocupado.
El scheduler elimina registros cancelados y también espera hasta 15 segundos.
Interrumpir no revierte efectos externos ni garantiza que una operación en vuelo pare.
Una caída abrupta puede omitir estos cierres; la recuperación durable usa PostgreSQL.

No se habilita spring.threads.virtual.enabled globalmente. Las validaciones siguen
limitadas a 5.000.000 bytes; hilos virtuales no vuelven ilimitadas memoria, base o GCS.
Ver [configuración](CONFIGURATION.md), [validación](OPERATION_COORDINATION.md#alta-y-validación-de-imágenes),
[outbox](OUTBOX_POLLER.md) y [bajas](OPERATION_COORDINATION.md#baja-de-imágenes-por-familia).
