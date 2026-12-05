# ADR 0003: intentos de avatar y confirmación asíncrona

> Las reglas de vencimiento, baja lógica, contratos de baja y publicación que
> resulten incompatibles quedan sustituidas por [ADR 0008](0008-avatar-upload-family-and-durable-outbox.md).

## Estado

Aceptada

## Decisión

User persiste cada autorización en `avatar_uploads` antes de devolver la URL firmada.
Varias solicitudes del mismo usuario son independientes y pueden permanecer
`UNCONFIRMED` simultáneamente. La firma remota ocurre fuera de la transacción de base;
la respuesta solo se entrega después del commit. Si falla la firma o el commit, no
se devuelve la URL al cliente. El POST conserva `200 OK` y su contrato público.

El orden de solicitud es la secuencia asignada al registrar el intento en la base,
entre solicitudes persistidas correctamente. Para solicitudes concurrentes, ese
registro define un orden total por usuario mediante bloqueo pesimista de su fila.
El mismo bloqueo protege la decisión sobre resultados. No se usan timestamps del
worker ni orden de recepción del mensaje para elegir el avatar.

El avatar actual es la solicitud más nueva entre las aprobadas. Una solicitud nueva
pendiente o rechazada no lo desplaza. Al aprobar una más nueva, el anterior pasa de
`VALID` a `EXPIRED/SUPERSEDED`. Si llega primero el resultado nuevo, una aprobación
posterior de una solicitud anterior se guarda directamente como `EXPIRED/SUPERSEDED`.
Los rechazos siempre quedan `REJECTED`. Un índice parcial de PostgreSQL asegura
un solo `VALID` por usuario. Bucket, nombre y generación del objeto aprobado quedan
persistidos en el intento; no se guardan URLs temporales.

La URL dura cinco minutos. El plazo para esperar confirmación es distinto: 24 horas
adicionales desde su vencimiento por defecto (`AVATAR_CONFIRMATION_GRACE`). El job
marca pendientes como `EXPIRED/NO_CONFIRMATION`, pero no borra el intento ni impide
procesar una validación auténtica demorada: esta puede llevarlo a `VALID`,
`EXPIRED/SUPERSEDED` o `REJECTED`. No se prolonga la URL. Si el propietario fue dado
de baja, una aprobación nueva se guarda como `EXPIRED/OWNER_INACTIVE` y conserva
la imagen sin pedir limpieza por ese motivo, según [ADR 0007](0007-profile-avatar-domain.md).

El listener consume resultados del worker, hace cambios, registra `event_id` en
`avatar_validation_inbox` y guarda eliminaciones en el outbox en una misma transacción.
El broker confirma consumo después del commit. El agregado también detecta resultados
repetidos o contradictorios para el mismo intento. Duplicados no repiten efectos;
conflictos y mensajes inválidos se rechazan a una DLQ. Los errores transitorios tienen
reintentos acotados antes de pasar a esa cola.

Las eliminaciones de archivos rechazados o reemplazados se publican de forma
asíncrona para BIS. Incluyen generaciones y `not_before`, posterior
al vencimiento de la URL original para impedir recrear un nombre recién borrado
con una URL todavía vigente. El outbox incorpora `exchange_name` opcional: eventos
existentes mantienen su destino configurado; los comandos de avatar usan otro exchange.

## Contratos y límites

Ver [AVATAR_EVENTS.md](../AVATAR_EVENTS.md). El worker debe publicar aprobación solo
después de validar contenido y almacenar el resultado en `avatars/<uploadId>` del
bucket validado. User comprueba referencias, tamaño y formato declarado contra su
contrato, sin consultar GCS sincrónicamente al consumir el evento.

BIS implementa validación y bajas y recibe GCS/Pub/Sub directamente; publica los
resultados por LavinMQ. Esta integración requiere configuración y despliegue. La limpieza de objetos sin evento de validación
requiere una política futura de reconciliación o lifecycle; el job solo expira registros.
La idempotencia se aplica al consumo de resultados: repetir el POST crea otro intento.
