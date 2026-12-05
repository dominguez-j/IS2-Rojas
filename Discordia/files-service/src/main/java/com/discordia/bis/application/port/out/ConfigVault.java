package com.discordia.bis.application.port.out;

import java.time.Duration;

/**
 * Parámetros no sensibles del entorno. Infraestructura los resuelve; los consumidores solo leen.
 */
public interface ConfigVault {
  /** Spring activation metadata for components that publish durable outbox work. */
  String IMAGE_OUTBOX_FLOWS =
      "${bis.validation.enabled:false} || ${bis.deletion.enabled:false} || ${bis.thumbnail.enabled:false}";

  String ATTACHMENT_REPLAY_ENABLED =
      "${bis.message-upload.confirmation.enabled:false} && ${bis.validation.outbox-event-dispatch:false}";
  String OUTBOX_FLOWS = IMAGE_OUTBOX_FLOWS + " || (" + ATTACHMENT_REPLAY_ENABLED + ")";
  String OUTBOX_EVENT_DISPATCH =
      "${bis.validation.outbox-event-dispatch:false} && (" + OUTBOX_FLOWS + ")";

  /** Presupuesto fijo por ciclo, igual al límite de los CHECK de PostgreSQL. */
  int TECHNICAL_ATTEMPT_LIMIT = 5;

  /**
   * @return si la API interna de URLs de avatar está habilitada
   */
  boolean avatarUrlEnabled();

  /**
   * @return audiencia esperada del ID token de User Service
   */
  String avatarUrlAudience();

  /**
   * @return sujeto de Google autorizado para las tres rutas de avatar
   */
  String avatarUrlCaller();

  /**
   * @return cuenta de servicio de Google usada para firmar URLs de avatar
   */
  String avatarUrlSigner();

  /**
   * @return expected audience of the service token for upload reservations
   */
  String messageUploadAudience();

  /**
   * @return allowed service account subject for upload reservations
   */
  String messageUploadCaller();

  /**
   * @return private bucket for message attachments
   */
  String messageUploadBucket();

  /**
   * @return whether new reservations admit durable cleanup work
   */
  boolean messageAttachmentCleanupEnabled();

  /**
   * @return fully qualified pull subscription for attachment finalizations when enabled
   */
  String messageUploadSubscription();

  /**
   * @return Google service account email used for remote signing
   */
  String messageUploadSigner();

  /**
   * @return HTTPS origin of Messaging for live attachment checks
   */
  String messageDownloadMessagingOrigin();

  /**
   * @return HTTPS origin of Servers Service for live channel checks
   */
  String messageDownloadServersOrigin();

  /**
   * @return Google subject of the Gateway identity authorized to request downloads
   */
  String messageDownloadGatewaySubject();

  /**
   * @return si se admite el barrido de TNs faltantes; requiere generación habilitada
   */
  boolean recoverMissingThumbnailFeatureEnabled();

  /**
   * @return duración positiva de cada ventana UTC de recuperación, inicialmente quince minutos
   */
  Duration missingThumbnailRecoveryInterval();

  /**
   * @return máximo positivo de candidatos leídos por página, inicialmente cien
   */
  int missingThumbnailRecoveryBatchSize();

  /**
   * @return parámetro enabled del flujo de miniaturas; se valida al habilitarlo
   */
  boolean thumbnailEnabled();

  /**
   * @return parámetro concurrency del flujo de miniaturas; se valida al habilitarlo
   */
  int thumbnailConcurrency();

  /**
   * @return parámetro lease del flujo de miniaturas; se valida al habilitarlo
   */
  Duration thumbnailLease();

  /**
   * @return intervalo de comprobación de trabajo recuperable de miniaturas faltantes
   */
  Duration thumbnailPollInterval();

  /**
   * @return parámetro http-timeout del flujo de miniaturas; se valida al habilitarlo
   */
  Duration thumbnailHttpTimeout();

  /**
   * @return parámetro signed-url-ttl del flujo de miniaturas; se valida al habilitarlo
   */
  Duration thumbnailSignedUrlTtl();

  /**
   * @return parámetro endpoint del flujo de miniaturas; se valida al habilitarlo
   */
  String thumbnailEndpoint();

  /**
   * @return parámetro signer del flujo de miniaturas; se valida al habilitarlo
   */
  String thumbnailSigner();

  /**
   * @return parámetro max-dimension del flujo de miniaturas; se valida al habilitarlo
   */
  int thumbnailMaxDimension();

  /**
   * @return parámetro quality del flujo de miniaturas; se valida al habilitarlo
   */
  int thumbnailQuality();

  /**
   * @return parámetro max-bytes del flujo de miniaturas; se valida al habilitarlo
   */
  int thumbnailMaxBytes();

  /**
   * @return máximo inclusivo positivo de ancho y alto, en píxeles
   */
  int validationMaxDimension();

  /**
   * @return máximo inclusivo positivo del producto ancho por alto
   */
  long validationMaxPixels();

  /**
   * @return máximo local de validaciones en platform threads
   */
  int validationConcurrency();

  /**
   * @return reserva durable de validación, de al menos un milisegundo
   */
  Duration validationLease();

  /**
   * @return nombre del bucket pendiente, sin URL
   */
  String pendingBucket();

  /**
   * @return nombre del bucket validado, sin URL
   */
  String validatedBucket();

  /**
   * @return máximo local de publicaciones
   */
  int outboxConcurrency();

  /**
   * @return reserva durable de publicación
   */
  Duration outboxLease();

  /**
   * @return espera máxima de confirmación del broker
   */
  Duration confirmTimeout();

  /**
   * @return máximo local de bajas
   */
  int deletionConcurrency();

  /**
   * @return reserva durable de bajas
   */
  Duration deletionLease();

  /**
   * @return consumidores locales de mensajes de baja
   */
  int deletionListenerConcurrency();

  /**
   * @return identificador completo de la suscripción pull
   */
  String pubSubSubscription();

  /**
   * @return capacidad de callbacks y mensajes pendientes
   */
  int pubSubConcurrency();

  /**
   * @return máximo de bytes pendientes en el Subscriber
   */
  long pubSubMaxOutstandingBytes();

  /**
   * @return plazo máximo de extensión de ACK
   */
  Duration pubSubMaxAckExtension();

  /**
   * @return si el flujo de validación está habilitado
   */
  boolean validationEnabled();

  /**
   * @return si el flujo de bajas está habilitado
   */
  boolean deletionEnabled();

  /**
   * @return si el cliente Pub/Sub está habilitado
   */
  boolean pubSubEnabled();

  /**
   * @return si el cliente Storage está habilitado
   */
  boolean storageEnabled();

  /**
   * @return si la persistencia de tareas está habilitada
   */
  boolean tasksEnabled();

  /**
   * @return máximo de conexiones locales de base
   */
  int databasePoolSize();

  /**
   * @return si Flyway está habilitado
   */
  boolean flywayEnabled();

  /**
   * @return puerto HTTP de probes
   */
  int serverPort();

  /**
   * @return etiqueta no sensible del entorno para logs
   */
  String environmentName();
}
