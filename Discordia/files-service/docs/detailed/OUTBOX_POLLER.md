# Publicación de resultados del outbox

## Despacho por evento

Con `BIS_OUTBOX_EVENT_DISPATCH=true`, el publicador se despierta para la
identidad de la tarea insertada, después del commit exterior. El modo habilita
un barrido de respaldo al iniciar y cada 12 horas. PostgreSQL admite una
ventana por grupo entre réplicas. La réplica que obtiene la ventana reclama
tareas elegibles al inicio de esa ventana con token y lease de PostgreSQL,
y continúa con la siguiente hasta agotar las disponibles. Cada reclamo y cada
confirmación usan transacciones cortas. Las esperas del broker ocurren fuera de
ellas. Las tareas con reserva activa y las que vencen después del corte
conservan las rutas de despacho y recuperación correspondientes. Con el flag en
`false`, los resultados pendientes quedan en el outbox hasta reactivar el publicador.

Los fallos reintentables despiertan localmente la misma tarea al vencer el
backoff. Si ese primer reclamo queda vacío, se vuelve a intentar una vez
250 ms después para cubrir un despertar anterior al vencimiento en PostgreSQL.
El barrido recupera señales locales perdidas por reinicio o saturación. El
quinto fallo emite un `ERROR` y deja la publicación pendiente, con la misma
identidad, para un barrido posterior.

## Qué publica

Pub/Sub notifica una carga finalizada en el bucket pendiente. FS lee esa generación,
comprueba de 1 a 5.000.000 bytes y estructura PNG/JPEG/WebP, sin decodificar todos los
píxeles. Si aprueba, copia esa versión al bucket validado; si rechaza de forma
concluyente, no copia. Un fallo técnico no equivale a rechazo.

La finalización guarda resultado, inbox, evento outbox y tarea PUBLISH_OUTBOX en
una transacción corta. La tarea identifica el event_id; el outbox guarda JSON,
tipo, exchange y routing key. Pub/Sub confirma la admisión durable antes del
procesamiento; el cierre del worker no espera a LavinMQ.

| Evento | Exchange | Routing key | Origen |
|---|---|---|---|
| AvatarValidationCompleted.v1 | avatar.events | avatar.validated.v1 | Resultado APPROVED o REJECTED |
| AvatarObjectsDeletionCompleted.v2 | avatar.events | avatar.deleted.v2 | Baja cerrada con marcadores y versiones comprobados |
| AvatarThumbnailCompleted.v1 | avatar.events | avatar.thumbnail.completed.v1 | Resultado de miniatura |
| EmojiValidationCompleted.v1 | emoji.events | emoji.validated.v1 | Resultado de validación del emoji |
| EmojiObjectsDeletionCompleted.v1 | emoji.events | emoji.deleted.v1 | Baja de emoji cerrada |
| MessageAttachmentUploadConfirmed.v1 | message.attachment-upload.v1 | message.attachment.upload.confirmed.v1 | Primera generación confirmada del adjunto |

Los destinatarios administran sus colas. El servicio de perfiles consume los
resultados de avatar, el servicio de servidores los de emoji y Messaging las
confirmaciones de adjuntos. La confirmación de adjuntos registra la reserva,
el evento y su tarea en el mismo commit antes del ACK de Pub/Sub.
El publicador utiliza los datos persistidos de cada evento; no conoce un nombre
de cola externa. Puede publicar otro tipo de evento si un flujo registra su outbox
y tarea PUBLISH_OUTBOX. No ejecuta inspección de imágenes ni operaciones GCS.

Contratos: [validación](../../contracts/AVATAR_VALIDATION.md) y
[bajas](OPERATION_COORDINATION.md#baja-de-imágenes-por-familia).

## Secuencia de publicación

1. El commit despierta al publicador por ID de tarea. El respaldo también puede
   seleccionar trabajo elegible al abrir la ventana de recuperación.
2. El ejecutor reserva capacidad antes del reclamo por ID con token y lease.
3. `PublishPendingEventUseCase` consulta el evento y publica JSON persistente
   con `message_id = event_id`. Espera publisher confirm y ausencia de retorno.
4. Tras la aceptación, confirma outbox SENT y tarea COMPLETED en una transacción.
5. El ejecutor devuelve el permiso en finally.

Dentro de cada trabajo, consultas y envío son secuenciales y sus esperas bloquean
ese hilo virtual. Se usa un virtual thread por trabajo, no ejecución reactiva;
el semáforo mantiene el límite configurado aunque el executor pueda crear más hilos.

Una consulta sin evento no prueba éxito: la consolidación comprueba el estado y
la reserva. Un token vencido no puede confirmar la base. Publisher confirm acredita
recepción por el broker, no procesamiento por el servicio de perfiles.

## Recuperación y fallos

La base reclama READY cuya fecha llegó y RUNNING con reserva vencida usando
FOR UPDATE SKIP LOCKED en una transacción corta. Asigna token y vencimiento;
el bloqueo SQL termina antes del envío al broker. Owner identifica al worker local,
pero el token de cada reclamo protege las escrituras.

Cada instancia tiene su semáforo: dos instancias con capacidad dos pueden publicar
cuatro eventos. El publicador no renueva la reserva. Si vence durante un envío,
otro worker puede recuperarlo; el primero podría haber enviado, aunque ya no pueda
confirmar base. También hay duplicados si cae después de publicar y antes del commit.
Se conserva event_id; el receptor deduplica. No se garantiza orden global.

Los primeros cuatro fallos técnicos programan reintentos a 10, 20, 40 y 80
segundos. El quinto conserva la tarea `READY` y el evento `PENDING`, con
elegibilidad después de 160 segundos. En el modo por eventos, el siguiente
barrido elegible retoma la publicación. El primer fallo de ese nuevo ciclo
vuelve a usar el backoff de 10 segundos. No se duerme un hilo durante el backoff.
Recuperar una reserva no incrementa por sí solo el contador. La migración V18
recupera publicaciones ya agotadas que conservan su tarea y su evento.

Fallo de reclamo: WARN y devuelve capacidad. Fallo de worker: registra lo que
corresponda y devuelve permiso; si escapa, emite WARN sin payload ni causa externa.
Los éxitos se registran tras commit. Ver [logging](LOGGING.md).

## Configuración

El publicador se habilita con los flujos de imágenes o con confirmación de
adjuntos y `BIS_OUTBOX_EVENT_DISPATCH=true`.
Los pools de publicación y eliminación son independientes.

| Variable | Inicial | Efecto |
|---|---|---|
| BIS_OUTBOX_CONCURRENCY | 2 | Publicaciones admitidas por instancia, 1–32 |
| BIS_OUTBOX_EVENT_DISPATCH | false | Habilita despacho poscommit y respaldo cada 12 h |
| BIS_OUTBOX_LEASE | 2m | Reserva durable del reclamo |
| BIS_OUTBOX_CONFIRM_TIMEOUT | 10s | Espera máxima del future de confirmación |

La reserva debe ser mayor que dos veces el timeout de confirmación. Es margen,
no un límite garantizado para conexión, consultas y envío completos. Ajustar capacidad
según memoria, conexiones y broker; no según hilos disponibles.
Cierre, reservas sobrantes y rechazos: [detalle común](PERIODIC_SCHEDULING.md).
Modelo de hilos y recursos: [notas importantes](../IMPORTANT.md).
