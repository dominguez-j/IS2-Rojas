# Aviso de confirmación de carga a Messaging

FS emite el aviso desde el outbox de publicación. Ver [AsyncAPI](asyncapi.yaml).

| Elemento | Valor |
| --- | --- |
| Dirección | FS → Messaging |
| Exchange directo durable | `message.attachment-upload.v1` |
| Routing key | `message.attachment.upload.confirmed.v1` |
| Tipo | `MessageAttachmentUploadConfirmed.v1` |
| Formato | JSON UTF-8, persistente, `application/json` |
| Identidad AMQP | `message_id` igual a `event_id` |

Messaging administra una cola durable compartida por sus réplicas. Los permisos
del broker reservan la publicación de esta ruta a FS. El publicador usa
publisher confirms y detecta mensajes sin ruta. El resultado y su evento
quedan registrados en la misma transacción en FS junto con la tarea de
publicación. El ACK de Pub/Sub sigue a ese commit. El disparo poscommit y el
barrido de 12 horas recuperan el envío por la misma identidad.

```json
{
  "event_type": "MessageAttachmentUploadConfirmed.v1",
  "event_id": "af75811f-67aa-46e1-8be9-cda5273c98a6",
  "upload_id": "af75811f-67aa-46e1-8be9-cda5273c98a6",
  "generation": 12345678901234567,
  "confirmed_at": "2026-11-19T10:00:00.123456Z"
}
```

FS confirma una sola generación por reserva. Por eso, `event_id` es el mismo
UUID canónico que `upload_id`. La generación se envía como un entero JSON
positivo de hasta 64 bits con signo. La fecha es el instante de confirmación
en FS, en UTC con hasta seis decimales y sufijo `Z` o `+00:00`. La reentrega
y el replay conservan el ID, la generación y la fecha de la primera
confirmación. Una generación o fecha diferente para el mismo ID es un conflicto.

Las reservas confirmadas antes de que FS registrara este aviso siguen disponibles por
la consulta de estado bajo demanda.

Messaging registra la confirmación tanto antes como después del vínculo. Envía
ACK tras persistirla o reconocer una entrega ya resuelta. Una preparación cerrada
o un vínculo borrado permanece terminal. Un conflicto conserva el resultado
anterior y genera un aviso. Los mensajes inválidos se rechazan sin reentrega.
Ante una falla técnica o una preparación todavía ausente, Messaging permite
una reentrega inmediata como máximo. El replay de validaciones pendientes es
responsabilidad de la fase 4. El evento acredita la existencia de la generación
verificada al confirmar. Cada descarga conserva sus controles de acceso.

## Replay de la confirmación

El replay usa exchanges directos durables con mensajes JSON persistentes,
publisher confirms y detección de mensajes sin ruta.

| Dirección | Exchange | Routing key | `event_type` |
| --- | --- | --- | --- |
| Messaging → FS | `message.attachment-upload-replay.v1` | `message.attachment.upload.replay.requested.v1` | `MessageAttachmentUploadReplayRequested.v1` |
| FS → Messaging | `message.attachment-upload.v1` | `message.attachment.upload.replay.closed.v1` | `MessageAttachmentUploadReplayClosed.v1` |

Ambos cuerpos contienen `event_type` y `upload_id`. `message_id` es el UUID
canónico de `upload_id`. FS administra la cola durable
`bis.attachment-upload.replay.requested.v1` y su DLQ
`bis.attachment-upload.replay.requested.v1.dlq`. Cada servicio administra sus
colas y el broker restringe permisos de publicación por identidad y exchange.

- Si la reserva está confirmada y abierta, FS reactiva el evento original
  `MessageAttachmentUploadConfirmed.v1` con los mismos campos e identidad.
  El evento enviado y la tarea de replay quedan pendientes en el mismo
  commit. Si ya está pendiente, conserva su tarea y su backoff.
- Si sigue pendiente, la solicitud termina sin publicar una respuesta.
  Messaging conserva el pendiente para el siguiente barrido de 12 horas.
- Si FS conoce un cierre terminal, publica `MessageAttachmentUploadReplayClosed.v1`.
  Messaging registra el cierre de la preparación pendiente antes del ACK y
  deja de pedir replay. Una reserva desconocida no constituye un cierre.

FS hace ACK después del commit o, para un cierre, después de la confirmación
del broker. Los mensajes inválidos van a la DLQ. Un fallo técnico admite una
reentrega inmediata y después deriva a la DLQ. Si falta el resultado, Messaging
puede volver a pedirlo en su barrido de 12 horas.
