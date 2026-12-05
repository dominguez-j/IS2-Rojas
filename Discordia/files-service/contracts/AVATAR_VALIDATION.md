# Resultado de validación

| Resultado | Exchange | Routing key | Consumidor |
|---|---|---|---|
| `AvatarValidationCompleted.v1` | `avatar.events` | `avatar.validated.v1` | Servicio de perfiles |
| `EmojiValidationCompleted.v1` | `emoji.events` | `emoji.validated.v1` | Servicio de servidores |
| `ServerIconValidationCompleted.v1` | `server-icon.events` | `server-icon.validated.v1` | Servicio de servidores |

Cada consumidor administra su cola. El resultado de un emoji usa los mismos
campos y condiciones que el ejemplo. Sus claves son `pending/emojis/<upload_id>`
y `emojis/<upload_id>`. El de un ícono de servidor también, con
`pending/server-icons/<upload_id>` y `server-icons/<upload_id>`.

```json
{
  "event_id": "a0251a3d-e109-4f66-9ee5-43e2fa4ba648",
  "event_type": "AvatarValidationCompleted.v1",
  "upload_id": "9c7a6b5d-4936-4a28-9e39-0519a6d2b42a",
  "outcome": "APPROVED",
  "source_bucket": "bucket-pendientes",
  "source_object": "pending/9c7a6b5d-4936-4a28-9e39-0519a6d2b42a",
  "source_generation": 123456789,
  "uploaded_at": "2026-10-08T12:00:00Z",
  "validated_at": "2026-10-08T12:00:03Z",
  "validated_bucket": "bucket-validados",
  "validated_object": "avatars/9c7a6b5d-4936-4a28-9e39-0519a6d2b42a",
  "validated_generation": 987654321,
  "content_type": "image/png",
  "size_bytes": 125000,
  "reason": null
}
```

| Campos | Condición |
|---|---|
| Identidad, fuente y fechas | Obligatorios; fuente del mismo `upload_id`, generación positiva |
| `outcome` | `APPROVED` o `REJECTED` |
| Destino, `content_type`, `size_bytes` | Obligatorios si `APPROVED`; destino del mismo intento; MIME `image/png`, `image/jpeg` o `image/webp`; 1–5.000.000 bytes |
| `reason` | Nulo en aprobación; obligatorio, no vacío y hasta 200 caracteres en rechazo |
| Rechazo | Omitir destino; tamaño/MIME son opcionales cuando no se pudieron determinar |

Aprobación: la versión validada existió antes de confirmar el resultado. No acredita
antivirus ni garantiza que siga existiendo después de una baja. Rechazo: negativo
concluyente de contenido, sin reintentos para aprobarlo. Error técnico: no enviar
`REJECTED`; conservar fallo y usar reintentos separados.
La comprobación de formato es estructural, sin decodificación completa de píxeles.
La aprobación exige dimensiones positivas dentro de los límites configurados en FS:
por defecto, hasta 8192 píxeles por dirección y 10.000.000 píxeles totales, inclusive.
Exceder el máximo por dirección produce `DIMENSIONS_OUT_OF_RANGE`; exceder el total
produce `PIXEL_COUNT_OUT_OF_RANGE`. Se conserva el primer rechazo concluyente.

El servicio de perfiles deduplica por `event_id`, aplica resultado e inbox en una transacción y luego
ACK. Selecciona avatar por secuencia de sus intentos, no por orden de llegada.
Un resultado tardío no restablece un intento cancelado. Tras rechazo, o ausencia
de resultado por 24 horas según su plazo, el servicio de perfiles solicita eliminación.
