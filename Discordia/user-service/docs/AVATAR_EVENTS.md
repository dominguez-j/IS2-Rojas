# Contratos de avatar: validación v1, miniatura v1, baja v3 y confirmación v2

La explicación introductoria del recorrido y de inbox/outbox está en
[AVATAR_FLOW.md](AVATAR_FLOW.md).
Los schemas y ejemplos legibles por herramientas están en el
[contrato AsyncAPI](asyncapi/asyncapi.json); ver la [guía](asyncapi/README.md)
para visualizarlo y validarlo.

## Resultado del worker

Exchange topic durable: `avatar.events`. Routing key: `avatar.validated.v1`.
Cola de User: `users.avatar.validation.v1`.
Publicar JSON persistente con publisher confirms y conservar `event_id` al reintentar.

```json
{
  "event_id": "a0251a3d-e109-4f66-9ee5-43e2fa4ba648",
  "event_type": "AvatarValidationCompleted.v1",
  "upload_id": "9c7a6b5d-4936-4a28-9e39-0519a6d2b42a",
  "outcome": "APPROVED",
  "source_bucket": "bucket-pendientes",
  "source_object": "pending/9c7a6b5d-4936-4a28-9e39-0519a6d2b42a",
  "source_generation": 123456789,
  "uploaded_at": "2026-10-03T12:01:00Z",
  "validated_at": "2026-10-03T12:01:03Z",
  "validated_bucket": "bucket-validados",
  "validated_object": "avatars/9c7a6b5d-4936-4a28-9e39-0519a6d2b42a",
  "validated_generation": 987654321,
  "content_type": "image/png",
  "size_bytes": 125000,
  "reason": null
}
```

`upload_id` se obtiene del nombre del objeto pendiente asignado por User. El propietario
se consulta en su base: no se confía en un username del evento. Las generaciones son
enteros positivos. Las fechas son UTC y describen finalización de carga y validación;
no deciden el orden del avatar. El resultado aprobado debe existir antes de publicar
el evento; el worker no debe sobrescribirlo con otra generación.

Para rechazo, conservar campos de identificación, fuente y fechas y usar
`outcome: "REJECTED"`, `reason` obligatorio de hasta 200 caracteres (por ejemplo
`INVALID_IMAGE`) y sin campos de destino. No incluir secretos ni contenido del archivo.
Solo las aprobaciones requieren destino, MIME PNG/JPEG/WebP y tamaño de 1 a 5.000.000 bytes.

Una segunda decisión contradictoria sobre el mismo intento se rechaza: v1 no modela
revalidaciones ni revocaciones. Restringir la publicación en el broker a la identidad
del worker; el payload no implementa autenticación adicional. Nunca permitir que los
clientes publiquen resultados.

Errores permanentes o agotados van al exchange `avatar.dlx` y cola durable
`users.avatar.validation.v1.dlq`. El listener tiene dos reintentos (tres ejecuciones)
con backoff; confirma consumo después del handler transaccional. Mensajes desconocidos,
malformados, mayores a 64 KiB o conflictivos necesitan revisión antes de reprocesarse.

## Miniatura generada

Exchange `avatar.events`, routing key `avatar.thumbnail.completed.v1`, tipo
`AvatarThumbnailCompleted.v1`. Cola propia `users.avatar.thumbnail.v1` y DLQ
`users.avatar.thumbnail.v1.dlq`. BIS publica desde su outbox con publisher confirms;
users-service no espera este evento para aprobar ni servir el original.

```json
{
  "event_id": "a0251a3d-e109-4f66-9ee5-43e2fa4ba648",
  "event_type": "AvatarThumbnailCompleted.v1",
  "upload_id": "9c7a6b5d-4936-4a28-9e39-0519a6d2b42a",
  "completed_at": "2026-10-30T12:00:03.123456Z",
  "outcome": "AVAILABLE",
  "thumbnail_bucket": "bucket-validados",
  "thumbnail_object": "thumbnails/9c7a6b5d-4936-4a28-9e39-0519a6d2b42a.webp",
  "thumbnail_generation": 987654321,
  "content_type": "image/webp",
  "size_bytes": 3844,
  "width": 192,
  "height": 256
}
```

Cada upload tiene como máximo una miniatura terminal. `AVAILABLE` exige bucket,
objeto `thumbnails/<upload_id>.webp`, generación, MIME `image/webp`, bytes y
dimensiones; `FAILED` exige `reason` y omite todos los campos de salida. Los motivos
son `OUTPUT_TOO_LARGE`, `INVALID_OUTPUT`, `INVALID_OUTPUT_DIMENSIONS` y
`TECHNICAL_ATTEMPTS_EXHAUSTED`. Una miniatura disponible no cambia el resultado de
validación del original ni lo restaura si fue cancelado.

El consumidor registra el resultado y el `event_id` en una transacción antes del ACK.
Duplicados se registran en `INFO` y se descartan. Mensajes malformados, mayores a
64 KiB, de un upload desconocido o con una confirmación terminal contradictoria van
a la DLQ. Los logs no incluyen cuerpos, URLs firmadas, credenciales ni detalles de
proveedores. Los detalles de almacenamiento y exposición están en
[AVATAR_THUMBNAILS.md](AVATAR_THUMBNAILS.md).

## Baja de una carga

Exchange avatar.commands, routing key avatar.delete.v3. Publicación en avatar_outbox.
BIS administra sus colas bis.avatar.deletion.v3 y bis.avatar.deletion.v3.dlq.

```json
{
  "event_id": "7e2145d1-b5de-4825-b812-37c3fe225210",
  "event_type": "AvatarObjectsDeletionRequested.v3",
  "deletion_id": "d845ef47-7315-3679-a990-e64c3397c80a",
  "request_no": 1,
  "upload_id": "9c7a6b5d-4936-4a28-9e39-0519a6d2b42a",
  "reason": "REMOVED",
  "not_before": "2026-10-15T12:06:00Z"
}
```

No se indican buckets, claves ni generaciones. El motivo, upload y fecha permanecen
estables durante toda la obligación. Reentrega conserva event_id y contenido.
Una nueva ejecución incrementa request_no y cambia event_id.

BIS puede admitir la baja antes de que exista archivo o resultado. El ACK solo acredita
admisión durable. Ejecuta desde not_before, conserva barreras y descubre sus versiones.

## Confirmación

Exchange avatar.events, routing key avatar.deleted.v2; cola propia users.avatar.deletion.v2,
con DLQ users.avatar.deletion.v2.dlq por defecto.

```json
{
  "event_id": "d8118b8a-2c0b-4aec-a55e-2fcfdcdfa62e",
  "event_type": "AvatarObjectsDeletionCompleted.v2",
  "deletion_id": "d845ef47-7315-3679-a990-e64c3397c80a",
  "upload_id": "9c7a6b5d-4936-4a28-9e39-0519a6d2b42a",
  "request_no": 1,
  "outcome": "COMPLETED",
  "completed_at": "2026-10-15T12:06:03Z"
}
```

No contiene objetos. Puede confirmar un número anterior conocido; no reabre una baja
completada. Perfiles guarda confirmación e inbox antes del ACK.
COMPLETED acredita limpieza de la familia y barreras, no purga irreversible de retención
del proveedor. Publisher confirm no equivale a este evento.

Errores permanentes/conflictos van a DLQ. Fallas transitorias en DLQ requieren revisar
la causa y reentregar conservando identidad; no se reinyectan contenidos inválidos.
La [guía operativa](AVATAR_OPERATIONS.md) explica los dos niveles de reintentos,
la migración conservadora del outbox y el corte coordinado del contrato.
