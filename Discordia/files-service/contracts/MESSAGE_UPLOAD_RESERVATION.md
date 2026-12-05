# Reserva de carga de un adjunto de mensaje

Contrato acordado para F2. El estado de implementación se sigue en el
[plan de JIRA-369](../docs/plans/MESSAGE_FILE_UPLOAD_PLAN.md#fase-2--reservar-y-firmar-cargas-en-fs).

Messaging Service (MS) autoriza el envío y pide la reserva a FS por
`POST /internal/v1/message-uploads`. FS responde con el ID y la URL en la misma
petición. MS devuelve esos datos al cliente, que sube el archivo directamente a GCS.

MS presenta un ID token de Google en `Authorization: Bearer`, con audiencia de
FS y permiso de invocación de Cloud Run. FS valida firma, emisor, audiencia,
vencimiento e identidad de servicio y admite exclusivamente a MS en esta ruta.
`actor_id` es el username canónico obtenido por MS de la sesión autenticada.

`Idempotency-Key` es un UUID generado por MS y conservado al reenviar una misma
preparación. La identidad de la reserva es el par `(actor_id, Idempotency-Key)`.

```json
{
  "actor_id": "lucia",
  "destination": {
    "type": "CHANNEL",
    "server_id": "aa011d26-da0a-446f-ab1b-158855e4da21",
    "channel_id": "1d0aa18b-92b6-4a67-8ea7-9f2991fd0542"
  },
  "filename": "informe.pdf"
}
```

Para `DM`, el destino contiene `conversation_id` en lugar de `server_id` y
`channel_id`. Todos los IDs de destino son UUID. El nombre se guarda por separado
de la clave del objeto. La clave es `server-files/<server_id>/<upload_id>` o
`dm-files/<upload_id>` en el bucket privado de adjuntos.

| Respuesta | Garantía |
| --- | --- |
| `200 OK` | Devuelve `upload_id`, `method` (`PUT`), `url`, `headers` y `expires_at` en UTC. Usa `Cache-Control: no-store`. Los reenvíos con los mismos datos conservan ID, objeto y vencimiento. |
| `400 INVALID_REQUEST` | Entrada obligatoria ausente o inválida. |
| `401` / `403` | Credencial ausente o inválida, o identidad ajena a MS. Cloud Run puede rechazar la petición antes de FS. |
| `409 IDEMPOTENCY_CONFLICT` | La clave de ese actor ya corresponde a otro destino o nombre. |
| `409 UPLOAD_EXPIRED` | El intento venció. Una nueva preparación usa una nueva clave y recibe otro `upload_id`. |
| `503 RESERVATION_UNAVAILABLE` | Fallo técnico de persistencia o firma. Reenviar la misma clave recupera la reserva si quedó confirmada. |

La reserva vence **7 minutos** después de crearse. La firma V4 autoriza un `PUT`
de **1 a 30.000.000 bytes** inclusive. El cliente envía los bytes del archivo y
las cabeceras firmadas que devuelve FS, `x-goog-if-generation-match: 0` y
`x-goog-content-length-range: 1,30000000`. La reserva confirma el intento. La
generación del objeto se confirma por separado [desde Pub/Sub](MESSAGE_UPLOAD_FINALIZATION.md).
Si se pierde la respuesta de
GCS y el reintento devuelve `412`, el flujo de asociación de F4 comprueba el
estado del intento antes de tratarlo como carga exitosa.

## Consultar el estado de una carga

MS llama a `GET /internal/v1/message-uploads/{upload_id}` con la misma identidad
de servicio y envía el actor de la reserva en `X-Upload-Actor`. FS busca el
intento por ID y dueño. Responde `200` con `{"status":"PENDING"}` mientras
espera la confirmación, `CONFIRMED` cuando persistió una generación o `CLOSED`
si el intento se cerró. Una reserva ausente o ajena recibe `404 UPLOAD_NOT_FOUND`.
Un fallo técnico devuelve `503`. Las respuestas usan `Cache-Control: no-store`.

La consulta se hace bajo demanda y sirve para resolver un `412` del reintento
de un PUT. Un `412` por sí solo deja el adjunto pendiente. MS usa el actor de
la sesión para verificar una carga propia. Cuando consulta por un mensaje
publicado, primero verifica que el adjunto siga asociado y que el solicitante
tenga permiso de lectura. El estado acredita la confirmación de la carga.
La autorización de descarga se evalúa al emitir la URL de lectura.
