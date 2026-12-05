# Preparar y asociar un adjunto a un mensaje

Messaging recibe `attachment.prepare` por WebSocket con `requestId`,
`filename` y exactamente un destino, `channelId` o `recipientUsername`.
El actor sale de la sesión. En canales verifica directamente con el servicio
de servidores los permisos `view_channels` y `send_messages`. Para un DM
comprueba el destinatario y calcula la conversación a partir de ambos usuarios.

`attachment.prepared` conserva `requestId` y devuelve `uploadId`, `url`,
`method`, `headers` y `expiresAt`. Messaging guarda el dueño y el destino
antes de devolver la preparación. Un reintento de la misma preparación conserva
su identidad y responde con el mismo intento de FS.

Tras subir el archivo, el cliente puede enviar un `attachmentUploadId` junto
con el texto en `message.send` o `dm.send`. Messaging vuelve a comprobar el
envío y guarda el vínculo exclusivo en la misma transacción que el mensaje.
Un reenvío del mismo `nonce` conserva el enlace. La misma carga queda
consumida para otros mensajes, incluso si luego se borra el original. Una
carga ajena, inexistente o ya consumida devuelve `attachment_unavailable`.

El ACK y el mensaje publicado incluyen `"attachment":{"uploadId":"…","status":"pending"}`.
El historial conserva el mismo vínculo. El texto se publica aun durante la
espera de confirmación de FS. El cliente puede consultar bajo demanda con
`attachment.check` y los campos `requestId` y `uploadId`. Para consultar
como lector de un mensaje, también envía `messageId`. Messaging comprueba el
vínculo, el estado del mensaje y los permisos de lectura antes de consultar
a FS en nombre del autor de la carga.

`attachment.status` conserva `requestId` y `uploadId`, y devuelve
`pending`, `confirmed` o `closed`. Ante un `412` del PUT, el cliente
puede consultar el intento propio y tratar la carga como confirmada solo
al recibir `confirmed`. El contrato de [consulta interna](MESSAGE_UPLOAD_RESERVATION.md#consultar-el-estado-de-una-carga)
describe lo que FS acredita. La descarga requiere su propia autorización.
