# Migración de los pollers de FS a despacho por LavinMQ

Plan de implementación independiente de la baja física de adjuntos. Aplica el
[ADR 0009](../adr/0009-async-work-dispatch.md) a los consumidores actuales.
Objetivo: que FS consulte PostgreSQL cuando reciba trabajo o toque un barrido
de recuperación, y eliminar los cuatro ciclos de un segundo.

## Cómo avanzar y retomar

Marcá `[x]` con evidencia del comportamiento verificado. Usá los ID de cada
tarea para registrar pruebas y retomar la fase. Las tareas **B** bloquean la
salida de su fase y las **L** se pueden completar más adelante. Si todas las
tareas quedaron verificadas, la fase está completada.

En cada cambio de comportamiento, reproducí el fallo con una prueba, implementá
lo mínimo y volvé a verificar después del refactor. Usá Maven Wrapper, Spotless,
las suites relacionadas y la cobertura exigida por el repositorio. La línea
base se medirá en local y puede avanzar en paralelo con la fase 1. Las fases 1
a 6 se pueden completar en un entorno aislado. La fase 7 exige evidencia de
staging antes de reactivar el despliegue habitual.

## Inventario

| Flujo | Disparador |
| --- | --- |
| Validación de imágenes | Admisión de Pub/Sub con inbox y tarea durables. |
| Miniaturas | La transacción que aprueba la imagen admite la tarea de miniatura. |
| Bajas de avatares y emojis | Comando externo admitido con su tarea y fecha `not_before`. |
| Reconciliación | Admisión por copia tardía registrada o búsqueda focalizada de obligaciones sin tarea. |
| Publicación de outbox | El commit que genera el resultado despierta al publicador por identidad. |

La recuperación de miniaturas faltantes conserva sus ventanas de 15 minutos.
La búsqueda focalizada de bajas sin tarea corre al arrancar y cada 12 horas.
[Configuración actual](../detailed/CONFIGURATION.md) · [Coordinación de operaciones](../detailed/OPERATION_COORDINATION.md)

## Diseño de la migración

- **Admisión.** Conservar la transacción corta de entrada y registrar tarea e
  intención en la misma unidad. Confirmar Pub/Sub o el comando externo tras el
  commit de admisión según el contrato de cada flujo. El resultado de negocio
  se comunica por evento al completar el flujo acordado.
- **Despertar tras el commit.** Despachar por identidad con capacidad acotada.
  Para `PUBLISH_OUTBOX`, el commit despierta al publicador local de esa tarea.
  Para los ejecutores, LavinMQ enruta la señal a una cola durable por flujo.
  Durante la espera de un `not_before` o un backoff, usar entrega diferida.
- **Ejecutar.** Reclamar en PostgreSQL por identidad con token, reserva y reloj
  del motor. Conservar precondiciones e idempotencia de GCS. Hacer ACK del
  subflujo tras persistir el desenlace y entregar sus responsabilidades a los
  subflujos sucesores. Guardar trabajo e intención juntos y solicitar el despacho
  poscommit antes del ACK. Donde el contrato del subflujo exige publicación al
  destinatario, esperar el confirm del broker y guardar el resultado antes de
  cerrar la tarea. Ante un fallo reintentable,
  persistir el fallo y la fecha de elegibilidad. Reencolar con demora o
  confirmar una entrega diferida antes de hacer ACK de la entrega anterior.
  La desconexión o el timeout recuperan entregas abiertas. El prefetch limita
  entregas sin ACK y el tiempo en espera desde la entrega cuenta para el
  timeout. Cinco minutos para validación es un punto de partida que se prueba
  según tiempos de GCS y capacidad disponible. El backoff de cada intento
  respeta la elegibilidad persistida.
- **Recuperar.** Un disparador independiente del broker ejecuta el respaldo cada
  12 horas por flujo. Buscar tanto intentos sin publicación confirmada como
  tareas elegibles sin avance cuya publicación sí se confirmó. Solo republicar
  con la misma identidad. Alinear los respaldos que consulten el mismo Neon
  cuando sea posible. Conservar una sola ventana reclamada entre réplicas. Una
  señal perdida puede esperar al próximo barrido y depende de que el broker
  esté disponible cuando se intente republicar.
- **Respaldo compartido.** Un disparador por instancia, al arrancar y cada 12 horas,
  pone en cola los grupos habilitados. Cada grupo adquiere en PostgreSQL su
  propia ventana compartida entre réplicas. En cada vuelta procesa una tanda con
  su ejecutor y conserva su corte y cursor para el próximo turno. Si tiene más
  trabajo, vuelve al final de la cola. Las señales de LavinMQ usan páginas de
  hasta 100 IDs, el outbox toma una publicación por turno y la búsqueda de
  obligaciones sin tarea admite hasta 100 reconciliaciones por turno.
- **Trabajo demorado que toma el respaldo.** Emitir un `WARN` estructurado por
  tarea que el barrido efectivamente despache
  si lleva al menos 15 minutos elegible. Usar el reloj de PostgreSQL al tomarla
  y contar desde la fecha más reciente entre su registro y su elegibilidad
  vigente (`next_attempt_at` en READY o `lease_until` en RUNNING con reserva vencida).
  Así una tarea recién admitida o que acaba de salir de `not_before`, del backoff
  o de una reserva activa queda fuera del aviso. Empezar con el mismo umbral para
  todos los flujos. Si las métricas muestran expectativas distintas, permitir
  un umbral por flujo sin guardarlo en cada tarea. Registrar `task_id`, flujo,
  antigüedad desde el registro y demora desde la elegibilidad. Para señales de
  LavinMQ, registrar tras el confirm. Para outbox, registrar al entregar el
  reclamo al ejecutor. El umbral solo afecta el log. El barrido despacha también
  trabajo reciente y conserva sus reglas de recuperación.
- **Alertar.** Conservar los intentos técnicos agotados y emitir `ERROR` con un
  código estable para Alloy. Al agotar el ciclo de envío, el outbox conserva
  elegible la publicación para un barrido posterior. Registrar el agotamiento de entregas de broker y
  la DLQ por separado. Una entrega repetida conserva el presupuesto técnico de
  la tarea en PostgreSQL.
- **Indisponibilidad de LavinMQ.** Reintentar cada publicación fallida con
  backoff exponencial y conservar su identidad durable. Un circuit breaker
  puede reducir llamadas de distintas tareas durante una caída común. Si se
  decide incorporarlo más adelante, las tareas aplazadas por circuito abierto
  conservan su presupuesto de intentos y vuelven a quedar elegibles.

## Fase 0 · Medir la línea base y preparar el cambio de modo

**Problema.** El costo en reposo se puede atribuir al flujo equivocado si se
mezclan reclamos de trabajo, recuperaciones, sondas y conexiones del pool.

**Solución.** Reproducir la configuración actual con PostgreSQL aislado y definir
la prueba de cambio de modo para cada flujo.

- [x] **B · 0.1 · Inventario del repositorio.** Identificados los cuatro intervalos de un segundo y los dos ciclos de recuperación de 15 minutos en `application.yml` y la documentación técnica.
- [ ] **B · 0.2 · Línea base local.** Medir consultas en reposo por flujo con los modos actuales. Identificar también las consultas periódicas de sondas, pools y recuperaciones.
- [ ] **B · 0.3 · Prueba de activación.** Definir cómo comprobar qué modo está activo, que solo una estrategia despacha por flujo y que quedan recuperables las filas previas. Verificar también el cambio de revisión con réplicas coexistentes.

## Fase 1 · Publicar el outbox al confirmar la transacción

**Estado actual.** Implementada en local detrás de `BIS_OUTBOX_EVENT_DISPATCH`.
El corte y la medición de reposo con Neon quedan en F7.

**Problema.** Cada resultado espera que un poller busque trabajo aunque su
identidad ya esté disponible cuando se guarda.

**Solución.** Despertar al publicador local por identidad tras el commit, con
capacidad acotada y respaldo indexado por ventana. Esta pieza permite que las
fases siguientes publiquen resultados con el mismo mecanismo.

- [x] **B · 1.1 · Pruebas locales de recuperación.** PostgreSQL verifica el despertar tras commit, el rollback, la exclusividad del reclamo y el trabajo compatible con el barrido. Las pruebas del publicador cubren timeout de confirmación, retorno y pérdida del token tras publicar. Las pruebas de despacho cubren drenado y saturación local.
- [x] **B · 1.2 · Implementación.** Reutiliza `PUBLISH_OUTBOX` y sus confirmaciones. La migración V17 permite reclamar una ventana de recuperación de 12 horas compartida entre réplicas. Se conserva el ID del evento ante reenvíos.
- [x] **B · 1.3 · Modo y logs.** La prueba de configuración comprueba que el flag activa el publicador y su respaldo. El `ERROR` estructurado alerta al terminar un ciclo de publicación. El evento queda pendiente para recuperación. Verificación local con `./mvnw clean verify spotless:check`.

## Fase 2 · Despachar bajas de avatares por LavinMQ

**Estado actual.** Implementada y verificada localmente detrás de
`BIS_AVATAR_DELETION_EVENT_DISPATCH`. El corte en staging queda en la fase 7.
Ver [activación y operación](../detailed/OPERATION_COORDINATION.md#baja-de-imágenes-por-familia).

**Problema.** El comando de baja queda admitido de forma durable, pero el
ejecutor actual sigue buscando trabajo cada segundo.

**Solución.** Despertar el ejecutor por identidad mediante una cola durable.
Conservar `not_before`, el reclamo con token y las precondiciones en GCS.

- [x] **B · 2.1 · Admisión y ejecución.** PostgreSQL prueba commit, rollback y elegibilidad. El receptor espera el cierre o el confirm de la entrega diferida antes del ACK. LavinMQ verifica el retraso con la topología de FS.
- [x] **B · 2.2 · Fallos y recuperación.** PostgreSQL verifica exclusividad entre dueños, recuperación de señales pendientes o perdidas y reemplazo de una reserva vencida. LavinMQ 2.11 verifica reencolado diferido, cierre de canal antes del ACK y DLQ. El contador técnico durable sigue siendo independiente del límite de entregas.
- [x] **B · 2.3 · Resultado.** El flujo guarda la confirmación para perfiles en el outbox existente. PostgreSQL verifica el cierre de la baja reclamada por identidad y la creación del resultado.

La prueba con broker aislado se incluye con `./mvnw -Dbis.test.lavinmq=true verify`.

## Fase 3 · Despachar la validación de avatares admitida por Pub/Sub

**Estado actual.** Implementada en local detrás de
`BIS_VALIDATION_EVENT_DISPATCH`. Ver [despacho por LavinMQ](../detailed/OPERATION_COORDINATION.md#alta-y-validación-de-imágenes).

**Problema.** Pub/Sub ya identifica qué imagen se cargó, pero el worker
levanta la tarea con un reclamo periódico.

**Solución.** Mantener el ACK de Pub/Sub después de la admisión durable y
despertar el ejecutor por identidad mediante LavinMQ. El ACK interno queda
ligado al desenlace o al reintento diferido.

- [x] **B · 3.1 · Admisión.** Las pruebas de Pub/Sub y PostgreSQL cubren ACK tras admisión, rollback, duplicados y fallo de publicación poscommit con la tarea y el presupuesto intactos.
- [x] **B · 3.2 · Ejecución.** La entrega reclama por identidad y reutiliza el ejecutor y las pruebas de cancelación, generaciones y promoción. Una reentrega terminal no repite GCS ni el resultado. El cierre conserva outbox y la admisión de miniatura. El despacho de la miniatura por LavinMQ corresponde a F4.
- [x] **B · 3.3 · Modo y recuperación.** El flag controla la activación del despacho y su respaldo. PostgreSQL prueba la recuperación de una señal perdida con confirm previo. LavinMQ 2.11 prueba la reentrega tras cierre de canal y la DLQ de validación.

## Fase 4 · Despachar la generación de miniaturas

**Estado actual.** Implementada y verificada localmente detrás de
`BIS_THUMBNAIL_EVENT_DISPATCH`. Ver [activación y operación](../detailed/THUMBNAILS_DESIGN.md#organización-del-código-y-persistencia).

**Problema.** La aprobación ya determina cuándo corresponde crear una miniatura,
pero su ejecutor consulta de forma continua.

**Solución.** Guardar la tarea y su intención en el commit que aprueba la
imagen y despachar después del commit. Activar este flujo por separado.

- [x] **B · 4.1 · Admisión y ejecución.** PostgreSQL verifica admisión única y la señal poscommit, incluida la ausencia de señal tras rollback. El reclamo por identidad reutiliza el ejecutor cubierto por las pruebas de cancelación concurrente y reserva obsoleta. La reentrega terminal no repite ImageKit ni el resultado.
- [x] **B · 4.2 · Dos mecanismos de recuperación.** El respaldo de 12 horas recupera señales de tareas ya admitidas. El barrido opcional de aprobaciones sin tarea conserva sus ventanas de 15 minutos y la comprobación periódica de trabajo recuperable.
- [x] **B · 4.3 · Modo.** PostgreSQL prueba la recuperación de una tarea preexistente con reserva vencida y señal confirmada pero perdida. LavinMQ 2.11 verifica reentrega tras cierre de canal y DLQ. La prueba de configuración verifica el despacho por separado del respaldo de miniaturas faltantes.

## Fase 5 · Despachar bajas de emojis

**Estado actual.** Implementada y verificada localmente detrás de
`BIS_EMOJI_DELETION_EVENT_DISPATCH`. V22 incluye tareas admitidas antes de activar
el modo. Ver [activación y operación](../detailed/OPERATION_COORDINATION.md#baja-de-imágenes-por-familia).

**Problema.** Las bajas de emojis comparten infraestructura con las de avatar,
pero tienen su propio comando, destinatario y condiciones de GCS.

**Solución.** Reutilizar el mecanismo de despacho y activar el flujo por separado
con su contrato vigente.

- [x] **B · 5.1 · Admisión y ejecución.** Las pruebas verifican admisión única tras commit, aislamiento por familia y reclamo por token. El modo reutiliza las precondiciones de generación del ejecutor de bajas y el ACK del consumidor común tras el cierre o el confirm de la demora.
- [x] **B · 5.2 · Compatibilidad.** PostgreSQL verifica los cuatro modos avatar/emoji, recuperación de tareas admitidas antes de activar, reentrega sin repetir GCS y confirmación por el outbox de emojis. LavinMQ prueba reencolado diferido, reentrega y DLQ en su cola propia.

## Fase 6 · Migrar la reconciliación de efectos inciertos

**Estado actual.** Implementada y verificada localmente detrás de
`BIS_RECONCILIATION_EVENT_DISPATCH`. Ver [activación de reconciliación](../detailed/OPERATION_COORDINATION.md#reconciliación-de-bajas).

**Problema.** Una promoción o una baja puede afectar GCS y quedar sin desenlace
persistido. La recuperación de una señal perdida cubre tareas existentes y
por sí sola no determina el efecto de una operación externa incierta.

**Solución.** Despachar las obligaciones de reconciliación conocidas por identidad
y conservar un respaldo focalizado con intervalo igual o mayor que 12 horas.

- [x] **B · 6.1 · Inventario de obligaciones.** La regla focalizada encuentra bajas activas vencidas sin tarea vigente. Las tareas existentes conservan su reserva y recuperación por identidad. El registro de una copia tardía en una carga cancelada admite la tarea en el mismo commit si falta. Las bajas agotadas conservan la vía de una solicitud nueva.
- [x] **B · 6.2 · Modo por eventos.** PostgreSQL verifica admisión por el respaldo focalizado y por copia tardía, reserva vencida tras un efecto en GCS simulado y cierre único con outbox. LavinMQ prueba reentrega y DLQ. La búsqueda focalizada y la recuperación de señales conservan ventanas independientes de 12 horas.

## Fase 7 · Verificar el corte y el reposo de Neon

Los ciclos de ejecución de un segundo de outbox, validación, bajas y miniaturas
se retiraron del código. Los flags pausan el despacho de cada flujo y sus
respaldos, y el trabajo durable conserva su elegibilidad. El barrido opt-in de
miniaturas faltantes es independiente y, si está habilitado, comprueba su trabajo
cada segundo por defecto. Medir también el pool de conexiones y las llamadas a
`/readyz`, que abre y comprueba una conexión con PostgreSQL.

| Criterio | Estado de la branch |
|---|---|
| 7.1 · Corte y pausa | Activación independiente verificada con pruebas de configuración; entrega diferida con LavinMQ aislado. Falta ensayar el corte y la reactivación con backlog y réplicas del entorno destino. |
| 7.2 · Recuperación y observabilidad | Pruebas locales cubren señales perdidas, reentrega y DLQ. La aplicación distingue el agotamiento técnico del de entregas. Falta probar los puntos de fallo y sus alertas en el despliegue. |
| 7.3 · Reposo y reactivación | Retiro de los cuatro ciclos confirmado en código. Faltan métricas de consultas, latencia, backlog y estado `Idle` en Neon. |
| 7.4 · Respaldos | Rotación local entre grupos, ventanas durables compartidas entre réplicas por grupo y `WARN` por despacho demorado implementados. Queda ensayar el corte y el comportamiento con varias réplicas en el destino. |
| 7.5 · Refactor | Los cinco disparadores de señales comparten el listener poscommit, el filtro por grupo y el cierre del registro de recuperación. |

- [ ] **B · 7.1 · Corte y reactivación en staging.** Verificar entregas diferidas, prefetch y timeout con las colas desplegadas. Pausar el despacho de un flujo y dejar tareas admitidas en PostgreSQL. Reactivar el flag en la revisión destino con varias réplicas y verificar que el respaldo recupere ese trabajo y que los reclamos y cierres sean idempotentes.
- [ ] **B · 7.2 · Recuperación y observabilidad.** Probar caída antes de publicar, pérdida después del confirm y caída del consumidor antes del ACK. Confirmar alertas de intentos técnicos agotados y de DLQ por separado.
- [ ] **B · 7.3 · Reposo y reactivación.** Verificar que los cuatro reclamos de un segundo desaparezcan. Observar desde el panel que el compute llegue a `Idle` durante una ventana sin tráfico que supere su plazo efectivo de autosuspensión. Comparar consultas, tiempo activo del compute, latencia de despacho y edad del backlog. Si sigue activo, identificar el acceso que lo mantiene despierto antes de reactivar FS con el Neon habitual.
- [ ] **B · 7.4 · Configuración final en el entorno destino.** Verificar los flags activos, la pausa y reactivación, y la recuperación con backlog y más de una réplica. Comprobar la entrega de los avisos al sistema de observabilidad.
- [x] **L · 7.5 · Refactor.** Compartir el disparador poscommit de los cinco flujos con señales en LavinMQ y conservar la activación por grupo.

F9 puede coordinar la baja de adjuntos con su propio disparo por eventos. La
migración conserva los contratos externos de las bajas y validaciones actuales.

[Autosuspensión de Neon](https://neon.com/docs/introduction/scale-to-zero).
