# Resultado de generación de miniatura

FS → el servicio de perfiles. Exchange durable `avatar.events`, routing key
`avatar.thumbnail.completed.v1`, tipo `AvatarThumbnailCompleted.v1`.

La miniatura del ícono de un servidor usa la misma generación y los mismos campos,
para el servicio de servidores: exchange `server-icon.events`, routing key
`server-icon.thumbnail.completed.v1`, tipo `ServerIconThumbnailCompleted.v1`. Los
emojis no generan miniatura.
El consumidor declara su propia cola y binding. Publicación mediante outbox con
confirmación de broker; no se espera su entrega para aprobar el original.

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

`event_id`, `event_type`, `upload_id`, `completed_at` y `outcome` son obligatorios.
Cada upload tiene una única miniatura; los reenvíos mantienen identidad y contenido.

| Resultado | Garantía y campos |
|---|---|
| AVAILABLE | Generación exacta de salida comprobada en el bucket validado; referencia GCS, MIME, bytes y dimensiones obligatorios; omitir reason |
| FAILED | Fallo terminal; reason obligatorio; omitir todos los campos de salida |

La salida es WebP estático, hasta 256 por dirección y 300.000 bytes comprimidos,
manteniendo proporciones y sin ampliar entradas pequeñas. Conserva transparencia
y aplica orientación EXIF. Para entradas animadas se solicita el primer fotograma.
Las dimensiones no garantizan memoria total del decodificador; los píxeles RGBA8
de 256 × 256 requieren hasta 256 KiB.

Motivos de fallo: `OUTPUT_TOO_LARGE`, `INVALID_OUTPUT`,
`INVALID_OUTPUT_DIMENSIONS` o `TECHNICAL_ATTEMPTS_EXHAUSTED`. El exceso de salida
no desencadena otra solicitud para la misma receta. Las fallas técnicas admiten
cinco intentos totales con backoff; no hay comando de reactivación en este contrato.
No se cambia retroactivamente la aprobación del original por falla de miniatura.

La generación está desactivada por defecto. Apagada no admite ni ejecuta tareas,
no solicita ImageKit y no emite un fallo por estar apagada. No hay barrido retroactivo
de originales aprobados con el flag apagado salvo al habilitar explícitamente
`BIS_RECOVER_MISSING_THUMBNAIL_FEATURE_ENABLED` junto con generación. Esa recuperación
admite tareas faltantes cada quince minutos y publica este mismo contrato mediante
el worker normal; no reactiva TNs con trabajo ya registrado.

Una cancelación por baja termina el trabajo pendiente sin resultado de miniatura.
Un evento AVAILABLE confirmado antes de cancelar puede llegar después de la baja;
el consumidor no debe restablecer un upload cancelado ni elegir avatar por orden
de llegada. AVAILABLE no garantiza existencia posterior a una baja.

El evento no contiene URL firmada, bytes ni referencias ImageKit. El acceso del
frontend se resuelve sobre GCS. FS no ofrece exactamente una ejecución externa:
un vencimiento o timeout puede repetir una transformación sin repetir el resultado
terminal durable. Conservar reglas comunes de [contratos](README.md).
