# Contratos asincrónicos de FS

Estado: carga, validación, baja y confirmación implementadas. Recursos externos
y permisos requieren verificación al integrar.

La [reserva HTTP de adjuntos de mensajes](MESSAGE_UPLOAD_RESERVATION.md) se documenta por separado. El [plan JIRA-369](../docs/plans/MESSAGE_FILE_UPLOAD_PLAN.md) registra las verificaciones pendientes.

Las [URLs internas de avatar](AVATAR_URLS.md) documentan la reserva PUT y las
firmas GET del original y la miniatura que consume el servicio de perfiles.

El [contrato de Messaging para adjuntos](MESSAGE_ATTACHMENT_MESSAGING.md) describe
la preparación, asociación al mensaje y consulta de estado por WebSocket.
La [descarga de adjuntos de mensajes](MESSAGE_ATTACHMENT_DOWNLOAD.md) documenta autorización,
firma y autorización después del borrado.
El [cierre de adjuntos abandonados](MESSAGE_ATTACHMENT_CLEANUP.md) define el
comando y la decisión entre FS y Messaging.
La [baja física de adjuntos vinculados](LINKED_ATTACHMENT_DELETION.md) define
el comando y resultado de un mensaje borrado.

| Mensaje | Sentido | Documento |
|---|---|---|
| GCS `OBJECT_FINALIZE` | Google → FS, Pub/Sub pull | [Carga](GCS_UPLOAD.md) |
| GCS `OBJECT_FINALIZE` de adjuntos | Google → FS, Pub/Sub pull dedicada | [Confirmación de adjuntos](MESSAGE_UPLOAD_FINALIZATION.md) |
| `MessageAttachmentUploadConfirmed.v1` | FS → Messaging, LavinMQ | [Aviso de confirmación](MESSAGE_ATTACHMENT_UPLOAD_CONFIRMED.md) |
| `MessageAttachmentUploadReplayRequested.v1` y `MessageAttachmentUploadReplayClosed.v1` | Entre Messaging y FS, LavinMQ | [Replay de confirmación](MESSAGE_ATTACHMENT_UPLOAD_CONFIRMED.md#replay-de-la-confirmación) |
| `AvatarValidationCompleted.v1` | FS → el servicio de perfiles, LavinMQ | [Validación](AVATAR_VALIDATION.md) |
| `EmojiValidationCompleted.v1` | FS → el servicio de servidores, LavinMQ | [Validación](AVATAR_VALIDATION.md) |
| `AvatarThumbnailCompleted.v1` | FS → el servicio de perfiles, LavinMQ | [Miniatura](AVATAR_THUMBNAIL.md) |
| `AvatarObjectsDeletionRequested.v3` | el servicio de perfiles → FS, LavinMQ | [Baja](AVATAR_DELETION.md) |
| `AvatarObjectsDeletionCompleted.v2` | FS → el servicio de perfiles, LavinMQ | [Confirmación](AVATAR_DELETION_RESULT.md) |
| `EmojiObjectsDeletionRequested.v1` y `EmojiObjectsDeletionCompleted.v1` | Entre FS y el servicio de servidores, LavinMQ | [AsyncAPI](asyncapi.yaml) |
| `ServerIconValidationCompleted.v1` | FS → el servicio de servidores, LavinMQ | [Validación](AVATAR_VALIDATION.md) |
| `ServerIconThumbnailCompleted.v1` | FS → el servicio de servidores, LavinMQ | [Miniatura](AVATAR_THUMBNAIL.md) |
| `ServerIconObjectsDeletionRequested.v1` y `ServerIconObjectsDeletionCompleted.v1` | Entre FS y el servicio de servidores, LavinMQ | [AsyncAPI](asyncapi.yaml) |

Validación de la especificación con WSL, nvm y Node 22:

```bash
nvm use 22
npx --yes @asyncapi/cli@6.2.0 validate contracts/asyncapi.yaml
```

La CLI es una herramienta externa temporal; no se incluye en el runtime ni en
las dependencias del proyecto.

## Reglas comunes

- JSON UTF-8, máximo 64 KiB en mensajes internos. Sin bytes de imágenes, URLs ni secretos.
- UUID para identidades propias; fechas ISO-8601 UTC. Generaciones GCS positivas;
  representarlas sin pérdida de precisión (Java `long`, no números flotantes).
- FS emite fechas con hasta seis decimales (microsegundos). Normalizar tiempos
  recibidos a esa precisión al persistir/comparar; no redondear hacia el futuro.
  Reenvíos conservan el mensaje original y su identidad, incluso si traía más decimales.
- Entrega con posibles duplicados y desorden. Un reenvío conserva `event_id` y
  contenido; cambiar contenido bajo el mismo ID es un conflicto, sin efectos nuevos.
- Publicadores autorizados por IAM/ACL. El campo `event_type` no autentica al emisor.
- Mensajes persistentes, colas/exchanges durables; confirmar publicación y detectar
  retornos sin destino. Confirmar recepción no significa terminar el trabajo.
- Duplicados conservan el resultado y no reinician contadores. Sin transacción única
  entre base, GCS y broker ni garantía de ejecución exactamente una vez.
- Fallas técnicas: hasta cinco intentos técnicos totales por ciclo (inicial y cuatro reintentos), con backoff
  exponencial desde diez segundos. Después, detener ese ciclo y conservar el fallo.
  La espera hasta `not_before` no consume intentos. Mensaje interno inválido: no ejecutar;
  enviar a la DLQ correspondiente, sin reintentos de contenido.
- Un error permanente no se convierte en aprobación, rechazo de contenido o baja
  completada. El servicio de perfiles recupera bajas sin confirmación con una solicitud nueva.

Los contratos admitidos son los de la tabla. La solicitud de baja y su confirmación
no transportan referencias físicas de GCS. Antes de habilitar publicación, comprobar
versiones y bindings compatibles; detener el despliegue ante mensajes de versiones
no admitidas o inconsistencias de datos. No convertir mensajes silenciosamente.

La [especificación AsyncAPI](asyncapi.yaml) describe los mismos mensajes y canales;
la versión documental no sustituye la versión de cada mensaje. Swagger/OpenAPI documenta los endpoints HTTP disponibles. AsyncAPI no agrega dependencias al worker.
