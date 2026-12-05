# ADR 0003: procesamiento recuperable con inbox y outbox

Estado: aceptado.

## Contexto

FS recibe mensajes que pueden repetirse y opera con GCS y LavinMQ. Una instancia
puede reiniciarse después de copiar un archivo o antes de publicar su resultado.
Mantener el progreso solo en memoria perdería trabajo; una transacción de base
no puede confirmar de forma atómica operaciones sobre esos sistemas externos.

## Decisión

Usar inbox + outbox en persistencia propia de FS, externa a sus instancias.
El almacenamiento elegido es PostgreSQL alojado en Neon.
Para validación, el inbox registra admisión y estado de procesamiento. El outbox
conserva eventos que deben publicarse. El flujo es:

1. Recibir el evento, comprobar identidad y bloquear el control del upload.
2. Guardar inbox ADMITTED y tarea VALIDATE_IMAGE en una transacción corta.
3. Tras el commit, confirmar ACK a Pub/Sub sin esperar GCS ni procesamiento.
4. Reclamar tareas con SKIP LOCKED, owner, token y lease desde PostgreSQL.
5. Descargar, validar y operar en GCS fuera de transacciones de base.
6. Con token vigente, guardar resultado, cierre de tarea, inbox y outbox juntos.
7. Publicar por outbox con confirms y reintentos que conservan event_id.

Duplicados de admisión no crean otro trabajo ni reinician contadores. Fallas
anteriores al commit se reentregan desde Pub/Sub. Tras el commit, la recuperación
pertenece a la tarea durable, aunque el ACK ya haya sido recibido por Google.
El negativo concluyente también queda registrado y publicado; no es falla técnica.

### Reclamos de validación y resultado único

El lease reduce ejecución concurrente habitual, sin garantizar exclusividad física.
Una pausa o petición larga puede superar la reserva y solaparse con la recuperación.
Los tokens protegen commits PostgreSQL; no cancelan I/O externa ni cómputo iniciado.
No mantener locks ni transacciones durante lectura, inspección o copia.
La renovación entre fases exige token vigente; no existe heartbeat periódico.
Cada instancia reserva capacidad local antes del reclamo; el semáforo no es un
bloqueo distribuido. Los workers de imágenes son platform threads y la recepción
Pub/Sub usa virtual threads, con capacidad independiente.

Identificar la operación por bucket/objeto/generación y usar un destino estable
para el intento. Las precondiciones siguen protegiendo efectos repetidos.

Copiar la generación exacta de origen con creación exclusiva del destino
(`ifGenerationMatch=0`). Si dos workers copian a la vez, uno crea el objeto vivo
y el otro encuentra incumplida la precondición. Ante `412`, leer el destino y
verificar procedencia del mismo intento y generación; si coincide, recuperar su
generación. No interpretar cualquier `412` o destino existente como éxito ni
sobrescribir un objeto de otra operación. Guardar procedencia con la copia.

En una transacción corta, usar una restricción única de operación para consolidar
inbox, resultado y outbox. Solo el worker que consolida la operación crea el
resultado y su evento; el otro conserva el resultado persistido antes de confirmar. Un conflicto entre resultados no se resuelve
sobrescribiendo ni eligiendo arbitrariamente el último. Conservar un único
`event_id` durable y no crear otro evento para un duplicado.
La comparación de resultados concurrentes está diferida; el código actual conserva
el primer resultado terminal sin comparar la propuesta posterior. Ver [notas importantes](../IMPORTANT.md#comparación-de-resultados-concurrentes--sin-implementar).

Si la copia tuvo éxito y el proceso cayó antes del commit, la reentrega puede
recuperar ese destino y completar la transacción. El outbox puede publicarse más
de una vez, siempre con la misma identidad. Estas garantías protegen duplicados
de validación; crear solo si falta no impide recrear un destino borrado.

### Coordinación con eliminación

Se conservan marcadores vacíos permanentes en las claves pendiente y validada
del upload cancelado. Cargas firmadas y promociones exigen destino ausente;
el marcador bloquea escrituras tardías con una precondición GCS. Si ya existe
una imagen propia, se reemplaza condicionalmente por generación, sin dejar la
clave vacía. Después se limpian versiones anteriores y se comprueban ambos
marcadores antes de consolidar la baja. Así se resuelve una copia incierta sin
deducir su finalización por timeout. Detalle: [implementación de bajas](../detailed/OPERATION_COORDINATION.md#baja-de-imágenes-por-familia).

Consecuencias: un objeto pequeño permanente por clave cancelada; cargas simples
PUT V4 con condición firmada de ausencia, UUID nunca reutilizado y permisos que
impidan sobrescribir o borrar marcadores. Lifecycle debe conservarlos; no se
sirven como imágenes. Los marcadores pueden compartirse entre bajas de un mismo
upload, conservando la identidad de cada obligación.

El borrado concurrente necesita un control distinto al de validar dos veces.
Una validación no debe consolidar una nueva aprobación después de que el borrado
de ese intento haya sido admitido. Una lectura o copia GCS ya iniciada no se
cancela de forma atómica con una transacción PostgreSQL.

Usar una marca durable de baja por intento y registrar promociones antes de
iniciar la copia. Serializar admisión de baja y consolidación de aprobación con
el mismo control PostgreSQL, mediante transacciones cortas. Una baja admitida
impide nuevas promociones y nuevas aprobaciones. Una copia ya admitida puede
terminar antes de instalar el marcador: la obligación de baja durable cubre su
limpieza y el registro de promoción permite comprobar su procedencia. Si el worker
cae, recuperar esa obligación consultando sus claves. Una copia que intenta
terminar después del marcador falla por su precondición de destino inexistente.

Limpiar solo generaciones/copias comprobadas del mismo intento. Recuperar obligaciones
sin tarea con la búsqueda focalizada al arrancar y según el modo de reconciliación.
No recorrer todos los avatares ni cerrar
incertidumbre por timeout. Se acepta aparición temporal de copias, con recuperación
durable; no se promete atomicidad PostgreSQL/GCS ni purga de retención del proveedor.
Detalle: [coordinación de operaciones](../detailed/OPERATION_COORDINATION.md).

Las operaciones GCS usan versiones exactas y precondiciones para recuperar una
copia ya realizada. No mantener transacciones de base durante esas operaciones.
Una caída tras admisión deja trabajo durable; al vencer el lease, otra instancia
lo reclama y recupera sus efectos. Una caída entre admisión y ACK permite reentrega
sin duplicar la tarea. La publicación no condiciona el ACK de admisión.

Para borrados, admitir comando, inbox de recepción, marca y tareas en una
transacción; después commit y ACK, sin esperar `not_before`. Cada instancia reclama
lotes vencidos con `FOR UPDATE SKIP LOCKED`, token y reserva temporal. GCS ocurre
fuera de transacción; finalizar requiere token vigente. Otra instancia recupera
reservas vencidas. No sincronizar schedulers ni dormir threads hasta la fecha.

La baja tiene ID estable; reenvíos mantienen ID de mensaje y contenido. Solicitudes
nuevas tienen ID nuevo y número creciente: reactivan ciclos agotados, se incorporan
a ciclos activos sin reiniciar contadores y no repiten una baja completada.
Confirmación e inicio de su publicación se guardan juntos después de resolver
versiones y copias inciertas. Reenviar confirmación conserva identidad.
Ver [contratos](../../contracts/README.md).

## Razones y consecuencias

Conservar todos los inbox/outbox por ahora, sin purga.
Al agotar cinco intentos técnicos por ciclo, terminar el intento automático conservando
su fallo, sin declararlo éxito. La publicación de outbox cierra su ciclo de
reintentos inmediatos con una alerta y queda pendiente para recuperación.
No confundir descartar una petición con eliminar
su auditoría o los bytes de la imagen. El contrato exige
confirmación y reintento desde el servicio de perfiles; los requisitos
están en [contrato de baja](../AVATAR_FLOW.md).

Priorizar la sencillez del camino normal: tolerar cómputo duplicado y concentrar
reconciliación en operaciones interrumpidas. No trasladar el costo habitual a
barridos completos de buckets ni prometer recuperación acotada durante una caída
externa permanente.

Este patrón evita perder resultados entre procesamiento y publicación, tolera
reinicios y mantiene independientes a FS y el servicio de perfiles. Las instancias siguen siendo
stateless: el progreso está fuera de ellas y no requiere afinidad.

Puede haber publicaciones repetidas si el proceso cae antes de registrar una
confirmación; los receptores deben deduplicar. El patrón exige persistencia,
recuperación y limpieza, sin garantizar exactamente una vez de extremo a extremo.
No usar tablas del servicio de perfiles. PostgreSQL conserva las validaciones
admitidas y sus reintentos aunque Pub/Sub ya haya recibido ACK. No prometer ejecución
exactamente una vez ni recuperación durante indisponibilidad permanente.

Reglas técnicas: [consistencia y asincronía](../../ARCHITECTURE.md).
Detalle operativo: [coordinación de operaciones](../detailed/OPERATION_COORDINATION.md).
