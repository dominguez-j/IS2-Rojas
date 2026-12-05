# Descarga autorizada de adjuntos de mensajes

El cliente autenticado consulta `GET /api/v1/attachments/{uploadId}/download`
en el Gateway. El Gateway valida la sesión y reenvía el namespace público
`/api/v1/attachments` y sus subrutas a FS, que decide qué métodos y operaciones
admite. El Gateway reemplaza cualquier cabecera de actor aportada por el cliente
y envía a FS `X-Download-Actor` con su identidad de Cloud Run. FS permite
la descarga a la identidad del Gateway configurada.

FS elige el flujo según el destino de la reserva.

## Canal

FS toma el canal y el servidor de la reserva. Consulta a Servers Service por
HTTP para comprobar que el par coincide, que el canal es de texto y que el
lector tiene el permiso efectivo `view_channels`. Consulta a Messaging
mediante `GET /internal/message-attachments/{uploadId}/channel-link?channelId=…`
para comprobar el vínculo con un mensaje publicado y vigente. Las dos
consultas usan la credencial interna del proyecto. Messaging responde `204`
por un vínculo vigente y `404` para cualquier otro vínculo.

## Mensaje directo

FS obtiene la conversación de la reserva y solicita por cada firma
`GET /internal/message-attachments/{uploadId}/dm-authorization?conversationId={conversationId}&username={actor}`
a Messaging. Usa `Authorization: Internal <credencial interna>` como para el
vínculo de canal. El actor proviene de la sesión autenticada en el Gateway.

Messaging comprueba en una lectura del estado confirmado que el actor integra
la conversación y que el adjunto sigue vinculado a un mensaje publicado y
vigente en ella. Responde `200` con `{"message_id":"<UUID>"}` si autoriza y
`404` si la conversación, el acceso o el vínculo no están disponibles. Devuelve
`401` con credenciales inválidas y `503` con el servicio deshabilitado. Para
FS, cualquier otro resultado, timeout o cuerpo de éxito inválido es una falla
reintentable. FS consulta de nuevo incluso si ya autorizó el mismo adjunto.

## Respuestas al cliente

| Resultado de FS | Significado |
|---|---|
| `200` con `url` y `expires_in: 300` | URL V4 de GET fijada a la generación confirmada. Fuerza descarga como adjunto con el nombre saneado. |
| `403 FORBIDDEN` | El lector carece de permiso de canal. |
| `404 NOT_FOUND` | La reserva está ausente o cerrada, el vínculo no está vigente o el actor carece de acceso al DM. |
| `409 UPLOAD_PENDING` | El lector está autorizado y el vínculo existe. FS aún no confirmó la generación. |
| `503 DOWNLOAD_UNAVAILABLE` | No se pudo comprobar una garantía o generar la URL. |

Las respuestas del flujo usan `Cache-Control: no-store`. La URL otorga acceso
hasta su vencimiento. El cliente descarga los bytes directamente de GCS.

## Borrado del mensaje

En canales y DM, el commit del borrado lógico en Messaging determina el corte.
Las consultas de vínculo posteriores devuelven `404`. Si FS recibió una
respuesta favorable antes del commit, puede terminar de firmar. La URL emitida
conserva su vencimiento de cinco minutos y el borrado físico puede impedir
usarla antes de que venza.
