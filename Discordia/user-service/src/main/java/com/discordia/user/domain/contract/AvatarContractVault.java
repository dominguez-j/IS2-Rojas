package com.discordia.user.domain.contract;

/** Catálogo de contratos de avatares; no contiene configuración del entorno ni credenciales. */
public interface AvatarContractVault {
  /** Patrón exacto de la confirmación v2 aceptada por el consumidor. */
  String DELETION_COMPLETED_PATTERN = "AvatarObjectsDeletionCompleted\\.v2";

  /** Patrón exacto del resultado de validación v1, que no cambia con las bajas. */
  String VALIDATION_COMPLETED_PATTERN = "AvatarValidationCompleted\\.v1";

  /** Decisiones de contenido admitidas en el resultado, distintas de fallas técnicas. */
  String VALIDATION_OUTCOME_PATTERN = "APPROVED|REJECTED";

  /** Tipo del comando v3 que autoriza eliminar una familia por upload_id. */
  String DELETION_REQUESTED = "AvatarObjectsDeletionRequested.v3";

  /** Tipo de confirmación v2 emitida después de la limpieza física. */
  String DELETION_COMPLETED = "AvatarObjectsDeletionCompleted.v2";

  /** Tipo del resultado de inspección y promoción recibido desde BIS. */
  String VALIDATION_COMPLETED = "AvatarValidationCompleted.v1";

  /** Patrón exacto del resultado terminal de miniatura v1. */
  String THUMBNAIL_COMPLETED_PATTERN = "AvatarThumbnailCompleted\\.v1";

  /** Resultados terminales admitidos para la generación de miniatura. */
  String THUMBNAIL_OUTCOME_PATTERN = "AVAILABLE|FAILED";

  /** Tipo del resultado terminal de miniatura emitido por BIS. */
  String THUMBNAIL_COMPLETED = "AvatarThumbnailCompleted.v1";

  /** Routing key del resultado terminal de miniatura v1. */
  String THUMBNAIL_ROUTING = "avatar.thumbnail.completed.v1";

  /** Miniatura generada y disponible en el bucket validado. */
  String AVAILABLE = "AVAILABLE";

  /** Fallo terminal de generación; no modifica la aprobación del original. */
  String FAILED = "FAILED";

  /** Prefijo de las claves de miniatura dentro del bucket validado. */
  String THUMBNAIL_PREFIX = "thumbnails/";

  /** Sufijo de la clave de miniatura generada para un upload_id. */
  String THUMBNAIL_SUFFIX = ".webp";

  /** Máximo de segundos de vigencia de una URL de miniatura, incluso si la general es mayor. */
  long MAX_THUMBNAIL_URL_TTL_SECONDS = 300;

  /** Exchange contractual al que BIS publica resultados. */
  String EVENTS_EXCHANGE = "avatar.events";

  /** Exchange contractual al que perfiles publica bajas. */
  String COMMANDS_EXCHANGE = "avatar.commands";

  /** Exchange destinado a mensajes de avatar rechazados definitivamente. */
  String DEAD_LETTER_EXCHANGE = "avatar.dlx";

  /** Routing key del resultado de validación v1. */
  String VALIDATION_ROUTING = "avatar.validated.v1";

  /** Routing key del comando de baja v3. */
  String DELETION_ROUTING = "avatar.delete.v3";

  /** Routing key de la confirmación de baja v2. */
  String COMPLETION_ROUTING = "avatar.deleted.v2";

  /** Identificador estable "event_id" del protocolo de mensajes o firma de avatares. */
  String EVENT_ID = "event_id";

  /** Identificador estable "event_type" del protocolo de mensajes o firma de avatares. */
  String EVENT_TYPE = "event_type";

  /** Identificador estable "deletion_id" del protocolo de mensajes o firma de avatares. */
  String DELETION_ID = "deletion_id";

  /** Identificador estable "request_no" del protocolo de mensajes o firma de avatares. */
  String REQUEST_NO = "request_no";

  /** Identificador estable "upload_id" del protocolo de mensajes o firma de avatares. */
  String UPLOAD_ID = "upload_id";

  /** Identificador estable "reason" del protocolo de mensajes o firma de avatares. */
  String REASON = "reason";

  /** Identificador estable "not_before" del protocolo de mensajes o firma de avatares. */
  String NOT_BEFORE = "not_before";

  /** Resultado contractual de una baja física terminada; no basta un ACK del broker. */
  String COMPLETED = "COMPLETED";

  /** Contenido aprobado y copia validada disponible según el contrato de BIS. */
  String APPROVED = "APPROVED";

  /** Rechazo concluyente de contenido; no representa una falla técnica. */
  String REJECTED = "REJECTED";

  /** Motivo de cancelación explícita del avatar y los intentos anteriores. */
  String REMOVED = "REMOVED";

  /** Motivo del descarte de una imagen porque otra solicitud aprobada es más reciente. */
  String SUPERSEDED = "SUPERSEDED";

  /** Motivo de cancelación definitiva por vencimiento sin resultado. */
  String NO_CONFIRMATION = "NO_CONFIRMATION";

  /** Prefijo de carga usado por el firmante actual; no se transmite en bajas. */
  String PENDING_PREFIX = "pending/";

  /** Prefijo de la copia aprobada requerido por el contrato de validación actual. */
  String APPROVED_PREFIX = "avatars/";

  /** Identificador estable "Content-Type" del protocolo de mensajes o firma de avatares. */
  String CONTENT_TYPE = "Content-Type";

  /**
   * Identificador estable "x-goog-content-length-range" del protocolo de mensajes o firma de
   * avatares.
   */
  String CONTENT_LENGTH_RANGE = "x-goog-content-length-range";

  /**
   * Identificador estable "x-goog-if-generation-match" del protocolo de mensajes o firma de
   * avatares.
   */
  String GENERATION_MATCH = "x-goog-if-generation-match";

  /** Precondición GCS que permite crear solamente si no hay objeto vivo. */
  String CREATE_ONLY = "0";

  /** Identificador estable "generation" del protocolo de mensajes o firma de avatares. */
  String GENERATION = "generation";

  /** Identificador estable "X-Goog-Date=" del protocolo de mensajes o firma de avatares. */
  String SIGNED_DATE = "X-Goog-Date=";

  /** Identificador estable "uuuuMMdd'T'HHmmssX" del protocolo de mensajes o firma de avatares. */
  String SIGNED_DATE_FORMAT = "uuuuMMdd'T'HHmmssX";

  /** Identificador estable "application/json" del protocolo de mensajes o firma de avatares. */
  String JSON_CONTENT_TYPE = "application/json";

  /** Scope OAuth utilizado por la infraestructura de firma. */
  String GOOGLE_SCOPE = "https://www.googleapis.com/auth/cloud-platform";

  /** Namespace estable de la identidad de baja basada únicamente en upload_id. */
  String IDENTITY_PREFIX = "avatar-delete:";

  /** Sufijo usado al declarar la topología de colas de avatar. */
  String DLQ_SUFFIX = ".dlq";

  /** Sufijo usado al declarar la topología de colas de avatar. */
  String DEAD_ROUTING_SUFFIX = ".failed";

  /** Identificador estable "image/png" del protocolo de mensajes o firma de avatares. */
  String PNG = "image/png";

  /** Identificador estable "image/jpeg" del protocolo de mensajes o firma de avatares. */
  String JPEG = "image/jpeg";

  /** Identificador estable "image/webp" del protocolo de mensajes o firma de avatares. */
  String WEBP = "image/webp";

  /** Número de campos de la confirmación v2, que no admite campos adicionales. */
  int DELETION_CONFIRMATION_FIELD_COUNT = 7;

  /** Margen mínimo del contrato entre vencimiento de URL y borrado elegible. */
  long DELETION_SAFETY_SECONDS = 60;

  /** Tamaño máximo del mensaje de avatar en bytes. */
  int MAX_MESSAGE_BYTES = 65_536;

  /** Longitud máxima del motivo contractual de baja. */
  int MAX_REASON_LENGTH = 200;

  /** Longitud máxima de un bucket en el resultado de validación actual. */
  int MAX_BUCKET_LENGTH = 222;

  /** Longitud máxima de una clave en el resultado de validación actual. */
  int MAX_OBJECT_LENGTH = 1024;

  /** Límite de bytes de imagen acordado con BIS. */
  long MAX_UPLOAD_BYTES = 5_000_000;

  /** Máximo de bytes comprimidos de una miniatura generada. */
  long MAX_THUMBNAIL_BYTES = 300_000;

  /** Máximo de píxeles por dirección de una miniatura generada. */
  int MAX_THUMBNAIL_DIMENSION = 256;

  /** Motivo de fallo: la salida supera el máximo de bytes comprimidos. */
  String THUMBNAIL_OUTPUT_TOO_LARGE = "OUTPUT_TOO_LARGE";

  /** Motivo de fallo: la salida no es un WebP válido. */
  String THUMBNAIL_INVALID_OUTPUT = "INVALID_OUTPUT";

  /** Motivo de fallo: la salida excede las dimensiones permitidas. */
  String THUMBNAIL_INVALID_DIMENSIONS = "INVALID_OUTPUT_DIMENSIONS";

  /** Motivo de fallo: se agotaron los intentos técnicos. */
  String THUMBNAIL_TECHNICAL_ATTEMPTS_EXHAUSTED = "TECHNICAL_ATTEMPTS_EXHAUSTED";
}
