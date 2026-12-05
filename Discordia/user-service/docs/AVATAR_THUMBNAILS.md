# Miniaturas de avatar

BIS puede generar una miniatura WebP para un avatar aprobado y publica el resultado
terminal en `AvatarThumbnailCompleted.v1`. Users-service guarda esa miniatura en
una tabla propia, la expone en una ruta separada y nunca la firma junto con el
original. La miniatura no participa de la validación del avatar: el original sigue
siendo el único que determina si hay un avatar vigente.

## Relación y almacenamiento

La migración `V22__avatar_thumbnails.sql` agrega:

| Tabla | Propósito |
|---|---|
| `avatar_thumbnails` | Una fila como máximo por `upload_id`, con el resultado terminal y la referencia GCS opcional. |
| `avatar_thumbnail_inbox` | Deduplicación por `event_id`, con el `upload_id` que lo produjo. |

`avatar_thumbnails.upload_id` es clave primaria y referencia a `avatar_uploads`.
La fila se crea cuando llega el primer evento terminal, no al registrar la carga.
No hay backfill de avatares existentes. La relación es 1:1 estricta: dos terminales
distintos para el mismo upload son inconsistentes y se derivan a la DLQ.

Estados posibles:

| Estado | Significado | ¿Se sirve? |
|---|---|---|
| `AVAILABLE` | Salida WebP verificada con bucket, objeto, generación, MIME, bytes y dimensiones. | Solo si el `upload_id` es el avatar `VALID` actual. |
| `FAILED` | Fallo terminal con `reason`; no hay referencia de salida. | Nunca. |
| `INVALIDATED` | Se conserva la referencia o el fallo para auditoría, con `invalidated_at`. | Nunca. |

La base refuerza las combinaciones: `AVAILABLE` exige `image/webp`, 1 a 300.000
bytes y dimensiones de 1 a 256; `FAILED` exige uno de los motivos conocidos y
prohíbe campos de salida. Las filas no se borran al eliminar el avatar; solo se
invalidan.

## Evento y deduplicación

El contrato completo está en [AVATAR_EVENTS.md](AVATAR_EVENTS.md). Resumen:

- Exchange `avatar.events`, routing key `avatar.thumbnail.completed.v1`.
- Cola por defecto `users.avatar.thumbnail.v1`; DLQ `users.avatar.thumbnail.v1.dlq`.
- `AVAILABLE` exige `thumbnail_object` exactamente `thumbnails/<upload_id>.webp`.
- `FAILED` exige `reason` y omite todos los campos de salida.

El handler bloquea al propietario, busca el recibo del `event_id` y registra
resultado e inbox en la misma transacción antes del ACK:

| Caso | Acción |
|---|---|
| Evento nuevo y upload conocido | Guarda `AVAILABLE`/`FAILED` o `INVALIDATED` si el original ya no está activo. |
| Mismo `event_id` y mismo upload | Registra `INFO` y descarta sin escribir de nuevo. |
| Mismo `event_id` para otro upload | Falla y va a la DLQ. |
| Terminal ya registrado con otro resultado | Registra `WARN` sin datos sensibles y va a la DLQ. |
| Upload desconocido, JSON inválido, tamaño mayor a 64 KiB o campos inconsistentes | Va a la DLQ. |

Un resultado tardío para un upload cancelado, expirado, reemplazado o rechazado se
guarda como `INVALIDATED` para auditoría y nunca se sirve. Una confirmación tardía
no revive el original.

## Invalidación

`AvatarThumbnailInvalidator` se ejecuta dentro de la transacción del caso de uso que
vuelve inaccesible la miniatura:

- `DELETE /avatar` invalida todas las miniaturas de las cargas del propietario.
- El vencimiento de una carga invalida la miniatura de esa carga.
- El procesamiento de validación invalida la miniatura del avatar anterior cuando
  es reemplazado, y la del intento cuando el resultado no deja un avatar `VALID`.

Una URL ya firmada puede seguir funcionando hasta su vencimiento aunque la fila se
invalide después. Es un límite aceptado del acceso directo a GCS. La eliminación
física de objetos la ejecuta BIS de forma asíncrona a partir del pedido de baja.

## Endpoint

`GET /api/v1/users/profiles/{username}/avatar/thumbnail` requiere autenticación y
la misma autorización que `GET /avatar`. Responde `200` si el perfil existe, con
`Cache-Control: no-store`:

```json
{
  "uploadId": "9c7a6b5d-4936-4a28-9e39-0519a6d2b42a",
  "url": "https://storage.example.test/...",
  "expiresAt": "2026-10-30T12:05:00Z",
  "width": 192,
  "height": 256,
  "crop": { "width": 1920, "height": 1920, "centerX": 5000, "centerY": 5000, "radius": 8000 },
  "fallbackColor": "#5865F2"
}
```

- Sin avatar vigente: `uploadId`, `crop`, `url`, `expiresAt`, `width` y `height`
  son `null`; `fallbackColor` siempre está presente.
- Con avatar vigente pero sin miniatura servible: se devuelven `uploadId` y `crop`,
  y los campos de imagen quedan en `null`.
- Con miniatura `AVAILABLE` del avatar `VALID`: se firma una URL GET con vigencia
  máxima de 300 segundos, aunque la configuración general permita más.
- Con `AVATAR_THUMBNAIL_ENABLED=false`: se devuelven `uploadId` y `crop` del avatar
  vigente, pero nunca `url`, `expiresAt`, `width` ni `height`.
- Perfil inexistente o inactivo: `404`.
- Firma no disponible: `503` sin detalles del proveedor.

El original y la miniatura se firman por rutas distintas. `GET /avatar` continúa
firmando solo el original; esta ruta solo firma la miniatura y solo después de
comprobar que el avatar actual es `VALID`.

## Configuración

| Variable | Default | Uso |
|---|---|---|
| `AVATAR_THUMBNAIL_ENABLED` | `false` | Habilita el consumo de eventos y la firma de miniaturas. |
| `AVATAR_THUMBNAIL_QUEUE` | `users.avatar.thumbnail.v1` | Cola consumida por users-service. |
| `AVATAR_THUMBNAIL_ROUTING_KEY` | `avatar.thumbnail.completed.v1` | Binding al exchange durable. |
| `AVATAR_SIGNING_TTL_SECONDS` | `300` | TTL general; la miniatura lo limita a 300. |

La funcionalidad es opt-in, igual que en BIS: `AVATAR_THUMBNAIL_ENABLED=false` es
el valor predeterminado. Deshabilitada, users-service no inicia el consumidor de
`AvatarThumbnailCompleted.v1`, no guarda miniaturas nuevas y no firma miniaturas
existentes; el endpoint sigue respondiendo con `uploadId`, `crop` y
`fallbackColor`, y deja los campos de imagen en `null`. Habilitarla requiere
`AVATAR_THUMBNAIL_ENABLED=true` y reiniciar el servicio. No hay backfill: los
avatares ya aprobados conservan solo su original.

La cola y su DLQ se declaran en `AvatarMessagingConfiguration`. El bucket de salida
es siempre el bucket validado configurado; el firmante rechaza cualquier otro
bucket o una clave que no sea `thumbnails/<upload_id>.webp`.

## Código y pruebas

| Responsabilidad | Ubicación |
|---|---|
| Modelo y resultado | `domain/model/AvatarThumbnail.java`, `domain/model/valueObject/AvatarThumbnailResult.java` |
| Handler de evento | `application/command/processavatarthumbnail/` |
| Consulta y firma | `application/query/getavatarthumbnail/` |
| Invalidación | `application/service/avatar/AvatarThumbnailInvalidator.java` |
| Listener y DLQ | `adapter/in/messaging/AvatarThumbnailListener.java` |
| Persistencia | `adapter/out/persistence/{entity,repository,mapper}/.../avatar/` |
| Endpoint | `adapter/in/web/controller/UserProfileController.java` |

Las pruebas cubren eventos válidos, duplicados, inconsistencias, uploads
desconocidos, JSON inválido y sobredimensionado, firma con TTL acotado, endpoint
sin miniatura, firma fallida, invalidación por DELETE y las restricciones de la
migración sobre PostgreSQL descartable.


## Notificacion real-time y recorte

US publica `users.profile.thumbnail-updated.v1` en `USER_EVENTS_EXCHANGE` despues del
commit, sin outbox ni respuesta de Messaging. El payload contiene `username` y el
`uploadId` del avatar que origino la notificacion. Solo se notifica una TN servible
con el original aprobado, independientemente del orden de llegada de ambos resultados.

El recorte pertenece a `AvatarUpload`, no a `UserProfile` ni a `AvatarThumbnail`.
La consulta de TN y la del original leen el mismo `upload.crop()`. La TN no contiene
el recorte aplicado: BIS no recibe esas coordenadas. Al refrescar la TN, el cliente
actualiza bytes, dimensiones y crop a partir de la respuesta del endpoint de TN, sin
consultar el perfil general ni el original. El crop utiliza dimensiones del original;
no reemplazarlas por las dimensiones reducidas de la miniatura.

El aviso no contiene crop: podria quedar atrasado respecto a un PATCH posterior.
El uploadId tampoco ordena eventos ni identifica cambios de crop. Un PATCH que solo
modifica el recorte no publica actualmente este aviso; cubrir esa situacion requiere
reconciliacion o una ampliacion futura del flujo. Este cambio no implementa dicha
ampliacion ni cambia los contratos HTTP.
