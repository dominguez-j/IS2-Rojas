# URLs internas de avatar

Contrato HTTP para que el servicio de perfiles delegue en FS la reserva de carga y
la firma de descargas de avatares. FS emite el permiso; el cliente transfiere los
bytes directamente con GCS. El servicio de perfiles conserva la autorización, la
secuencia, el estado, el recorte y la selección del avatar.

Los tres endpoints son internos y comparten:

- ID token de Google con audiencia de FS y sujeto de la cuenta de User Service.
- `Cache-Control: no-store` en todas las respuestas.
- `503 SIGNING_UNAVAILABLE` cuando GCS/IAM no puede firmar.
- Destino limitado al origen HTTPS de FS; no se registran URLs ni tokens.

## Reservar una carga

`POST /internal/v1/avatar-uploads`

Cabecera obligatoria: `Idempotency-Key` UUID.

```json
{
  "owner": "lucia",
  "content_type": "image/png"
}
```

`owner` es el username canónico que envía User Service. FS no lo usa para
autorizar: solo lo conserva para idempotencia y auditoría. `content_type` se
limita a `image/png`, `image/jpeg` o `image/webp`.

Respuesta `200`:

```json
{
  "upload_id": "9c7a6b5d-4936-4a28-9e39-0519a6d2b42a",
  "method": "PUT",
  "url": "https://storage.googleapis.com/...",
  "headers": {
    "Content-Type": "image/png",
    "x-goog-content-length-range": "1,5000000",
    "x-goog-if-generation-match": "0"
  },
  "expires_at": "2026-10-03T12:05:00Z",
  "object_reference": {
    "bucket": "bucket-pendientes",
    "object": "pending/9c7a6b5d-4936-4a28-9e39-0519a6d2b42a"
  }
}
```

La reserva dura cinco minutos. La misma clave y contenido recuperan el mismo
`upload_id`, objeto y vencimiento. Un cambio de dueño o MIME devuelve
`409 IDEMPOTENCY_CONFLICT`. Una reserva vencida devuelve `409 UPLOAD_EXPIRED` y
requiere una clave nueva. Una reserva sin PUT no crea objeto ni trabajo de
validación.

Errores: `400 INVALID_REQUEST`, `409 IDEMPOTENCY_CONFLICT`, `409 UPLOAD_EXPIRED`,
`503 RESERVATION_UNAVAILABLE`. El primer `503` puede dejar una reserva confirmada;
reintentar con la misma clave la recupera.

## Firmar la descarga del original

`POST /internal/v1/avatar-downloads`

```json
{
  "object": "avatars/9c7a6b5d-4936-4a28-9e39-0519a6d2b42a",
  "generation": "987654321"
}
```

`object` debe ser `avatars/<upload_id>` y `generation` una cadena decimal positiva.
FS firma la generación exacta en el bucket validado; no consulta la última
generación de la clave.

Respuesta `200`:

```json
{
  "url": "https://storage.googleapis.com/...",
  "expires_at": "2026-10-03T12:05:00Z"
}
```

Errores: `400 INVALID_REQUEST` o `503 SIGNING_UNAVAILABLE`.

## Firmar la descarga de la miniatura

`POST /internal/v1/avatar-thumbnail-downloads`

El cuerpo es el mismo que el del original. `object` debe ser
`thumbnails/<upload_id>.webp`. La respuesta y los errores son idénticos.

## Precondiciones

- User Service verifica al propietario antes de reservar y persiste el intento
  antes de entregar la URL al cliente.
- Para descargar, User Service comprueba que el original siga vigente o que la
  miniatura pertenezca a ese original y esté disponible. Envía la referencia
  conservada a partir del evento.
- FS valida el bucket y la familia. Una URL firmada concede acceso a esa
  generación durante su vigencia; si la generación ya no existe, GCS responde
  al usarla.
- El CORS del bucket pendiente debe admitir los orígenes web y las cabeceras
  firmadas.
- La activación requiere `BIS_AVATAR_URL_ENABLED=true`, persistencia, GCS,
  buckets, audiencia, sujeto autorizado y cuenta firmante. Ver
  [configuración](../docs/detailed/CONFIGURATION.md#urls-de-avatar).
