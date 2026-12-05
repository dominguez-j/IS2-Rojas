package com.discordia.bis.application.port.out;

/**
 * Identificadores contractuales constantes de BIS. Los identificadores de mensajería son
 * constantes: cambiarlos requiere revisar contratos, productores y bindings. Los buckets son
 * configuración operativa y pertenecen a ConfigVault. No contiene secretos, estados de persistencia
 * ni colas de consumidores externos.
 */
public interface ContractVault {
  /** Vigencia máxima de una reserva de avatar y de las URLs de descarga. */
  long AVATAR_URL_TTL_SECONDS = 300;

  /** Ruta interna que reserva y firma una carga de avatar. */
  String AVATAR_UPLOAD_PATH = "/internal/v1/avatar-uploads";

  /** Ruta interna que firma la descarga del original aprobado. */
  String AVATAR_DOWNLOAD_PATH = "/internal/v1/avatar-downloads";

  /** Ruta interna que firma la descarga de una miniatura disponible. */
  String AVATAR_THUMBNAIL_DOWNLOAD_PATH = "/internal/v1/avatar-thumbnail-downloads";

  String RECONCILE_WORK_EXCHANGE = "bis.deletion.reconcile.work";
  String RECONCILE_WORK_QUEUE = "bis.deletion.reconcile.work.v1";
  String RECONCILE_WORK_ROUTE = "deletion.reconcile.execute.v1";
  String RECONCILE_WORK_DLX = "bis.deletion.reconcile.work.dead";
  String RECONCILE_WORK_DLQ = "bis.deletion.reconcile.work.v1.dlq";
  String RECONCILE_WORK_ALERT_QUEUE = "bis.deletion.reconcile.work.v1.dead-observer";
  String EMOJI_DELETE_WORK_EXCHANGE = "bis.emoji.deletion.work";
  String EMOJI_DELETE_WORK_QUEUE = "bis.emoji.deletion.work.v1";
  String EMOJI_DELETE_WORK_ROUTE = "emoji.delete.execute.v1";
  String EMOJI_DELETE_WORK_DLX = "bis.emoji.deletion.work.dead";
  String EMOJI_DELETE_WORK_DLQ = "bis.emoji.deletion.work.v1.dlq";
  String EMOJI_DELETE_WORK_ALERT_QUEUE = "bis.emoji.deletion.work.v1.dead-observer";
  String SERVER_ICON_DELETE_WORK_EXCHANGE = "bis.server-icon.deletion.work";
  String SERVER_ICON_DELETE_WORK_QUEUE = "bis.server-icon.deletion.work.v1";
  String SERVER_ICON_DELETE_WORK_ROUTE = "server-icon.delete.execute.v1";
  String SERVER_ICON_DELETE_WORK_DLX = "bis.server-icon.deletion.work.dead";
  String SERVER_ICON_DELETE_WORK_DLQ = "bis.server-icon.deletion.work.v1.dlq";
  String SERVER_ICON_DELETE_WORK_ALERT_QUEUE = "bis.server-icon.deletion.work.v1.dead-observer";
  String THUMBNAIL_WORK_EXCHANGE = "bis.thumbnail.work";
  String THUMBNAIL_WORK_QUEUE = "bis.thumbnail.work.v1";
  String THUMBNAIL_WORK_ROUTE = "thumbnail.generate.execute.v1";
  String THUMBNAIL_WORK_DLX = "bis.thumbnail.work.dead";
  String THUMBNAIL_WORK_DLQ = "bis.thumbnail.work.v1.dlq";
  String THUMBNAIL_WORK_ALERT_QUEUE = "bis.thumbnail.work.v1.dead-observer";
  String VALIDATION_WORK_EXCHANGE = "bis.image.validation.work";
  String VALIDATION_WORK_QUEUE = "bis.image.validation.work.v1";
  String VALIDATION_WORK_ROUTE = "image.validate.execute.v1";
  String VALIDATION_WORK_DLX = "bis.image.validation.work.dead";
  String VALIDATION_WORK_DLQ = "bis.image.validation.work.v1.dlq";
  String VALIDATION_WORK_ALERT_QUEUE = "bis.image.validation.work.v1.dead-observer";
  String AVATAR_DELETE_WORK_EXCHANGE = "bis.avatar.deletion.work";
  String AVATAR_DELETE_WORK_QUEUE = "bis.avatar.deletion.work.v1";
  String AVATAR_DELETE_WORK_ROUTE = "avatar.delete.execute.v1";
  String AVATAR_DELETE_WORK_DLX = "bis.avatar.deletion.work.dead";
  String AVATAR_DELETE_WORK_DLQ = "bis.avatar.deletion.work.v1.dlq";
  String AVATAR_DELETE_WORK_ALERT_QUEUE = "bis.avatar.deletion.work.v1.dead-observer";

  /** Exchange directo para la baja de adjuntos vinculados a mensajes borrados. */
  String LINKED_ATTACHMENT_DELETION_EXCHANGE = "message.attachment-deletion.v1";

  /** Comando de baja de un adjunto vinculado. */
  String LINKED_ATTACHMENT_DELETION_REQUEST = "message.attachment.deletion.requested.v1";

  /** Cola propia de BIS para bajas de adjuntos vinculados. */
  String LINKED_ATTACHMENT_DELETION_QUEUE = "bis.message.attachment-deletion.requested.v1";

  /** Resultado durable de la baja que consume Messaging. */
  String LINKED_ATTACHMENT_DELETION_RESULT = "message.attachment.deletion.result.v1";

  /** Exchange directo diferido para las señales internas de limpieza. */
  String ATTACHMENT_CLEANUP_DELAYED_EXCHANGE = "bis.message-attachment-cleanup.delayed.v1";

  /** Routing key de la señal interna de ejecución de limpieza. */
  String ATTACHMENT_CLEANUP_WAKE_ROUTE = "attachment.cleanup.wake.v1";

  /** Cola propia de BIS para procesar señales de limpieza elegibles. */
  String ATTACHMENT_CLEANUP_WAKE_QUEUE = "bis.message-attachment-cleanup.wake.v1";

  /** Exchange de comandos y resultados de cierre con Messaging. */
  String ATTACHMENT_CLEANUP_EXCHANGE = "bis.message-attachment-cleanup.v1";

  /** Comando dirigido a Messaging para resolver el cierre. */
  String ATTACHMENT_CLEANUP_CLOSE_ROUTE = "attachment.cleanup.close.v1";

  /** Resultado de cierre publicado por Messaging. */
  String ATTACHMENT_CLEANUP_RESULT_ROUTE = "attachment.cleanup.closure-result.v1";

  /** Cola propia de BIS para los resultados de cierre. */
  String ATTACHMENT_CLEANUP_RESULT_QUEUE = "bis.message-attachment-cleanup.closure-result.v1";

  /** Tipo público del resultado terminal de miniatura, independiente de validación. */
  String THUMBNAIL_COMPLETED_EVENT_TYPE = "AvatarThumbnailCompleted.v1";

  /** Binding de miniaturas; las colas consumidoras pertenecen al servicio de perfiles. */
  String THUMBNAIL_COMPLETED_ROUTING_KEY = "avatar.thumbnail.completed.v1";

  /** MIME fijo de la salida estática de miniaturas. */
  String THUMBNAIL_CONTENT_TYPE = "image/webp";

  /** Exchange durable de eventos de validación y confirmación de baja. */
  String EVENTS_EXCHANGE = "avatar.events";

  /** Exchange durable donde BIS recibe solicitudes de baja del servicio de perfiles. */
  String COMMANDS_EXCHANGE = "avatar.commands";

  /** Exchange de mensajes internos rechazados; no es una cola de resultados. */
  String DEAD_LETTER_EXCHANGE = "avatar.dlx";

  /** Tipo público del resultado de contenido; conserva versión v1. */
  String VALIDATION_COMPLETED_EVENT_TYPE = "AvatarValidationCompleted.v1";

  /** Binding de resultados de validación; el consumidor administra su cola. */
  String VALIDATION_COMPLETED_ROUTING_KEY = "avatar.validated.v1";

  /** Tipo público de solicitud de baja con identidades y número de ejecución v2. */
  String DELETION_REQUESTED_EVENT_TYPE = "AvatarObjectsDeletionRequested.v3";

  /** Binding de solicitudes de baja consumidas por BIS. */
  String DELETION_REQUESTED_ROUTING_KEY = "avatar.delete.v3";

  /** Tipo público de confirmación durable de baja; no es un resultado de validación. */
  String DELETION_COMPLETED_EVENT_TYPE = "AvatarObjectsDeletionCompleted.v2";

  /** Binding de confirmaciones de baja; el consumidor administra su cola. */
  String DELETION_COMPLETED_ROUTING_KEY = "avatar.deleted.v2";

  /** Valor outcome del contrato de confirmación de baja; no es un estado JPA. */
  String DELETION_COMPLETED_OUTCOME = "COMPLETED";

  /** Cola durable propia de BIS para solicitudes de baja v2. */
  String DELETION_QUEUE = "bis.avatar.deletion.v3";

  /** Cola propia de BIS para solicitudes de baja inválidas o contradictorias. */
  String DELETION_DEAD_LETTER_QUEUE = "bis.avatar.deletion.v3.dlq";

  /** Binding de la DLQ de bajas en el exchange de mensajes rechazados. */
  String DELETION_DEAD_LETTER_ROUTING_KEY = "bis.avatar.deletion.v3.dlq";

  /** Notificación GCS que inicia la validación de una generación finalizada. */
  String GCS_FINALIZE_EVENT_TYPE = "OBJECT_FINALIZE";

  /** Formato JSON de metadatos exigido a las notificaciones GCS. */
  String GCS_NOTIFICATION_PAYLOAD_FORMAT = "JSON_API_V1";

  /** MIME del marcador vacío permanente; no representa una imagen servible. */
  String DELETION_MARKER_CONTENT_TYPE = "application/x-bis-deletion-marker";

  String ATTACHMENT_FENCE_KIND = "message-attachment";
  String ATTACHMENT_FENCE_KIND_KEY = "bis-kind";
  String ATTACHMENT_FENCE_UPLOAD_KEY = "bis-upload-id";
  String ATTACHMENT_CONFIRMATION_EVENT = "MessageAttachmentUploadConfirmed.v1";
  String ATTACHMENT_CONFIRMATION_EXCHANGE = "message.attachment-upload.v1";
  String ATTACHMENT_CONFIRMATION_ROUTE = "message.attachment.upload.confirmed.v1";
  String ATTACHMENT_REPLAY_EXCHANGE = "message.attachment-upload-replay.v1";
  String ATTACHMENT_REPLAY_REQUEST_ROUTE = "message.attachment.upload.replay.requested.v1";
  String ATTACHMENT_REPLAY_REQUEST_EVENT = "MessageAttachmentUploadReplayRequested.v1";
  String ATTACHMENT_REPLAY_QUEUE = "bis.attachment-upload.replay.requested.v1";
  String ATTACHMENT_REPLAY_DLQ = "bis.attachment-upload.replay.requested.v1.dlq";
  String ATTACHMENT_REPLAY_CLOSED_ROUTE = "message.attachment.upload.replay.closed.v1";
  String ATTACHMENT_REPLAY_CLOSED_EVENT = "MessageAttachmentUploadReplayClosed.v1";

  /** Tipo del resultado de validación de un emoji personalizado. */
  String EMOJI_VALIDATION_COMPLETED_EVENT_TYPE = "EmojiValidationCompleted.v1";

  /** Exchange topic de eventos de emojis; el servicio de servidores declara su cola. */
  String EMOJI_EVENTS_EXCHANGE = "emoji.events";

  /** Routing key del resultado de validación de un emoji. */
  String EMOJI_VALIDATION_COMPLETED_ROUTING_KEY = "emoji.validated.v1";

  /** Exchange durable donde BIS recibe solicitudes de baja del servicio de servidores. */
  String EMOJI_COMMANDS_EXCHANGE = "emoji.commands";

  /** Exchange de solicitudes de baja de emojis rechazadas; no es una cola de resultados. */
  String EMOJI_DEAD_LETTER_EXCHANGE = "emoji.dlx";

  /** Tipo de la solicitud de baja de la familia de un emoji. */
  String EMOJI_DELETION_REQUESTED_EVENT_TYPE = "EmojiObjectsDeletionRequested.v1";

  /** Binding de solicitudes de baja de emojis consumidas por BIS. */
  String EMOJI_DELETION_REQUESTED_ROUTING_KEY = "emoji.delete.v1";

  /** Tipo de la confirmación durable de baja de un emoji. */
  String EMOJI_DELETION_COMPLETED_EVENT_TYPE = "EmojiObjectsDeletionCompleted.v1";

  /** Binding de confirmaciones de baja de emojis; el consumidor administra su cola. */
  String EMOJI_DELETION_COMPLETED_ROUTING_KEY = "emoji.deleted.v1";

  /** Cola durable propia de BIS para solicitudes de baja de emojis. */
  String EMOJI_DELETION_QUEUE = "bis.emoji.deletion.v1";

  /** Cola propia de BIS para solicitudes de baja de emojis inválidas o contradictorias. */
  String EMOJI_DELETION_DEAD_LETTER_QUEUE = "bis.emoji.deletion.v1.dlq";

  /** Binding de la DLQ de bajas de emojis en su exchange de mensajes rechazados. */
  String EMOJI_DELETION_DEAD_LETTER_ROUTING_KEY = "bis.emoji.deletion.v1.dlq";

  /** Tipo del resultado de validación del ícono de un servidor. */
  String SERVER_ICON_VALIDATION_COMPLETED_EVENT_TYPE = "ServerIconValidationCompleted.v1";

  /** Exchange topic de eventos de íconos de servidor; el servicio de servidores declara su cola. */
  String SERVER_ICON_EVENTS_EXCHANGE = "server-icon.events";

  /** Routing key del resultado de validación de un ícono de servidor. */
  String SERVER_ICON_VALIDATION_COMPLETED_ROUTING_KEY = "server-icon.validated.v1";

  /** Tipo del resultado terminal de la miniatura de un ícono de servidor. */
  String SERVER_ICON_THUMBNAIL_COMPLETED_EVENT_TYPE = "ServerIconThumbnailCompleted.v1";

  /** Routing key del resultado de la miniatura de un ícono de servidor. */
  String SERVER_ICON_THUMBNAIL_COMPLETED_ROUTING_KEY = "server-icon.thumbnail.completed.v1";

  /** Exchange durable donde BIS recibe solicitudes de baja de íconos del servicio de servidores. */
  String SERVER_ICON_COMMANDS_EXCHANGE = "server-icon.commands";

  /** Exchange de solicitudes de baja de íconos rechazadas; no es una cola de resultados. */
  String SERVER_ICON_DEAD_LETTER_EXCHANGE = "server-icon.dlx";

  /** Tipo de la solicitud de baja de la familia de un ícono de servidor. */
  String SERVER_ICON_DELETION_REQUESTED_EVENT_TYPE = "ServerIconObjectsDeletionRequested.v1";

  /** Binding de solicitudes de baja de íconos consumidas por BIS. */
  String SERVER_ICON_DELETION_REQUESTED_ROUTING_KEY = "server-icon.delete.v1";

  /** Tipo de la confirmación durable de baja de un ícono de servidor. */
  String SERVER_ICON_DELETION_COMPLETED_EVENT_TYPE = "ServerIconObjectsDeletionCompleted.v1";

  /** Binding de confirmaciones de baja de íconos; el consumidor administra su cola. */
  String SERVER_ICON_DELETION_COMPLETED_ROUTING_KEY = "server-icon.deleted.v1";

  /** Cola durable propia de BIS para solicitudes de baja de íconos de servidor. */
  String SERVER_ICON_DELETION_QUEUE = "bis.server-icon.deletion.v1";

  /** Cola propia de BIS para solicitudes de baja de íconos inválidas o contradictorias. */
  String SERVER_ICON_DELETION_DEAD_LETTER_QUEUE = "bis.server-icon.deletion.v1.dlq";

  /** Binding de la DLQ de bajas de íconos en su exchange de mensajes rechazados. */
  String SERVER_ICON_DELETION_DEAD_LETTER_ROUTING_KEY = "bis.server-icon.deletion.v1.dlq";
}
