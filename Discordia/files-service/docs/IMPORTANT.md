# Notas importantes: recursos y mejoras diferidas

Se implementan flujos asincrónicos con VThreads y PThreads, según el tipo de tarea.

Conservar semáforos, reservas PostgreSQL, tokens, timeouts y recuperación. VThreads no vuelven ilimitados a la base o al broker ni coordinan instancias. Ver [programación y cierre](detailed/PERIODIC_SCHEDULING.md) y [outbox](detailed/OUTBOX_POLLER.md).

## Retención de intentos y registros de archivos

Una reserva de adjunto crea estado durable aunque el usuario abandone la carga
o publique el mensaje sin vincularla. El cierre y la limpieza de adjuntos
abandonados pueden eliminar generaciones de GCS y conservan el registro de
la reserva. Un volumen sostenido de preparaciones abandonadas puede aumentar
las filas y el trabajo de limpieza. La retención de identificadores no impide
generar nuevos UUID.

Los avatares también conservan el estado durable de los intentos admitidos.
Las miniaturas se registran bajo el mismo `upload_id` de la imagen y agregan
estado de generación y coordinación. FS no tiene una purga general de estos
registros. Las filas y los metadatos pueden acumularse aunque los bytes se
hayan borrado. La política de retención queda diferida. Una evaluación futura
debe considerar referencias activas, reentregas, eventos tardíos y las
garantías de idempotencia y cierre.

[Reservas de adjuntos](../contracts/MESSAGE_UPLOAD_RESERVATION.md) ·
[Limpieza de adjuntos abandonados](../contracts/MESSAGE_ATTACHMENT_CLEANUP.md) ·
[Coordinación de operaciones](detailed/OPERATION_COORDINATION.md)

## Resultado de inspección reutilizable — diferido

Decisión: no persistir un resultado intermedio ni reutilizar promociones para evitar inspecciones por ahora. Con pocas instancias y validación estructural acotada, se acepta repetir trabajo; no hay costo extraordinario medido que justifique ampliar el modelo de recuperación.

Un estado de validación `COPIED` acredita una copia precedida de inspección positiva; no guarda el resultado completo ni garantiza que siga vigente la imagen. Una tarea recuperada sin estado terminal vuelve a inspeccionar.

Una mejora futura podría guardar resultado, MIME/formato, tamaño y motivo ligados al bucket/clave/generación exactos de origen; definir también qué reglas permiten reutilizarlo. Ese commit permitiría recuperar tanto aprobaciones como rechazos tras fallos de promoción o consolidación. No evitaría repetir una inspección si falla su guardado ni impediría que dos workers hayan empezado antes de persistirla. La cancelación seguiría impidiendo promover o consolidar una nueva aprobación, sin convertir la inspección positiva en una imagen vigente.

## Comparación de resultados concurrentes — sin implementar

`CompleteValidationUseCase` conserva el resultado cuando el inbox ya está terminal y retorna sin compararlo con el resultado propuesto. Esto evita sobrescritura y duplicación de eventos; no detecta discrepancias entre inspecciones concurrentes. Una ejecución puede además terminar antes de llamar a `complete`, al encontrar el estado terminal en la comprobación previa a promover. Comparar solo en `complete` no observaría todas las discrepancias.

La misma generación, con los mismos bytes, reglas y lectores, debería producir
la misma decisión. La concurrencia por sí sola no cambia el resultado. Una
discrepancia podría evidenciar un bug, lectores/configuración diferentes o
revisiones distintas del validador que convivan durante un despliegue. No se ha
demostrado que ocurra en el flujo actual.

Detectar una discrepancia no define cómo resolverla. Una futura implementación
necesitaría especificar qué se compara, qué evidencia conserva y cómo se alerta,
sin sustituir silenciosamente el resultado ya comunicado. No agregar ahora nuevas
reglas de arbitraje, revocación ni revalidación.

## Reservas de baja y operaciones largas — renovación periódica diferida

La tarea se reclama con token y reserva; la baja instala fences, renueva una vez
la reserva y limpia versiones. No hay heartbeat durante toda la operación GCS.
Con la configuración inicial la reserva es de dos minutos. Si vence mientras una
llamada sigue en vuelo, otro worker puede reclamar la tarea y solaparse con ella.
El token vigente protege las escrituras de consolidación; no detiene peticiones
externas del worker anterior. Semáforos locales tampoco impiden ese solapamiento
entre instancias. Las operaciones exactas e idempotentes permiten recuperar efectos.

Decisión: conservar este mecanismo para el volumen actual. Si la duración de la
limpieza se aproxima al lease o aparecen recuperaciones solapadas, evaluar ajustar
la reserva o renovarla periódicamente solo con token vigente. Un heartbeat también
debe detenerse al finalizar y, si pierde propiedad, impedir nuevas operaciones sin
prometer cancelar las que ya están en vuelo. Un lease mayor retrasa la recuperación
tras una caída; no es una mejora gratuita. No implementar esos cambios por ahora.

## Locks y tamaño de las transacciones — optimización diferida

Las transacciones actuales no abarcan GCS ni esperas del broker. Los locks sobre
`upload_control` ordenan admisión de cancelación, registro de promociones y
consolidación de resultados del mismo upload; no serializan uploads diferentes
ni mantienen bloqueada la fila durante toda la inspección.

No separar admisión, marca de cancelación, delivery/inbox y tarea en commits
independientes. Tampoco separar el cierre de una validación o baja de su inbox,
outbox y tarea de publicación, ni SENT de la finalización de su tarea. Esas unidades
atómicas evitan estados parciales cuya recuperación exigiría un protocolo adicional.
Dividir commands no obliga a dividir esas transacciones.

Hay margen de evaluación sin romper atomicidad: reducir consultas repetidas,
revisar flushes y secciones puramente de cálculo bajo lock, o hacer menos restrictiva
la preparación inicial manteniendo las comprobaciones decisivas posteriores.
Mover lecturas fuera del lock exige revalidar datos que puedan cambiar; fragmentar
commits aumenta viajes a PostgreSQL y puede agregar carreras o interbloqueos.

Decisión: no optimizar ni fragmentar transacciones ahora. Con pocas instancias y
baja contención esperada, el beneficio es pequeño o no demostrado y no justifica
la complejidad. Medir duración de transacciones, esperas de lock, consultas y
latencia de base antes de proponer cambios; una función corta no prueba que una
transacción tenga baja latencia. Conservar el orden de locks y cubrir carreras,
rollback e idempotencia si se retoma la mejora.
