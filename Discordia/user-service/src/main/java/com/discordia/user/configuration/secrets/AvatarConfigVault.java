package com.discordia.user.configuration.secrets;

import java.time.Duration;

/** Configuración no sensible del flujo de avatares; no contiene credenciales. */
public interface AvatarConfigVault {
  /** Vigencia de la credencial de impersonación del firmante, independiente de la URL. */
  default int signerCredentialTtlSeconds() {
    return 300;
  }

  /** Vigencia de URLs PUT/GET y credenciales de impersonación. */
  default long signedUrlTtlSeconds() {
    return 300;
  }

  /** Margen de seguridad de baja después del vencimiento de la URL. */
  default long deletionSafetySeconds() {
    return 60;
  }

  /** Permite detener solamente la publicación de avatares durante el corte. */
  default boolean outboxEnabled() {
    return true;
  }

  /** Espera máxima de cierre antes de interrumpir tareas locales. */
  default long outboxShutdownWaitSeconds() {
    return 15;
  }

  /** Intervalo del publicador específico de avatares. */
  default long outboxPollMs() {
    return 1000;
  }

  /** Publicaciones simultáneas por instancia. */
  default int outboxConcurrency() {
    return 2;
  }

  /** Duración recuperable del reclamo. */
  default Duration outboxLease() {
    return Duration.ofMinutes(2);
  }

  /** Espera máxima del confirm. */
  default Duration outboxConfirmTimeout() {
    return Duration.ofSeconds(5);
  }

  /** Backoff inicial de publicación, independiente del ciclo de borrado BIS. */
  default Duration outboxInitialBackoff() {
    return Duration.ofSeconds(10);
  }

  /** Tope de espera entre fallos sucesivos. */
  default Duration outboxMaximumBackoff() {
    return Duration.ofMinutes(5);
  }

  /** Fallos a partir de los cuales emitir alerta operativa, sin abandonar el evento. */
  default int outboxAlertThreshold() {
    return 5;
  }

  /** Máximo de registros procesados por job. */
  default int jobBatchSize() {
    return 100;
  }

  /**
   * @return nombre del bucket donde el firmante local autoriza las cargas pendientes; no se usa
   *     para validar eventos
   */
  String pendingBucket();

  /**
   * @return nombre del bucket validado que usa el firmante local para restringir sus URLs; el
   *     dominio no compara con este valor el bucket de un evento
   */
  String validatedBucket();

  /**
   * @return identidad no sensible de la cuenta usada para firmar
   */
  String signerServiceAccount();

  /**
   * @return espera positiva después del vencimiento de la URL antes de cancelar definitivamente
   */
  Duration confirmationGrace();

  /**
   * @return exchange donde se reciben resultados de BIS
   */
  String eventsExchange();

  /**
   * @return exchange donde se publican solicitudes de baja
   */
  String commandsExchange();

  /**
   * @return exchange para mensajes rechazados por los consumidores
   */
  String deadLetterExchange();

  /**
   * @return cola propia que recibe resultados de validación
   */
  String validationQueue();

  /**
   * @return routing key del resultado de validación v1
   */
  String validationRoutingKey();

  /**
   * @return routing key del comando de baja v3
   */
  String cleanupRoutingKey();

  /**
   * @return color visual usado cuando no hay preferencia guardada
   */
  String defaultFallbackColor();

  /**
   * @return si se habilitan los consumidores de resultados de avatar
   */
  boolean listenerEnabled();

  /**
   * @return si el job cancela intentos cuyo plazo de confirmación venció
   */
  boolean expirationEnabled();

  /**
   * @return intervalo positivo entre revisiones de intentos, en milisegundos
   */
  long expirationPollMs();

  /**
   * @return cola propia que recibe confirmaciones de baja v2
   */
  String deletionQueue();

  /**
   * @return routing key de la confirmación de baja v2
   */
  String deletionRoutingKey();

  /**
   * @return espera positiva desde la elegibilidad y publicación antes de solicitar otro ciclo
   */
  Duration deletionRetryInterval();

  /**
   * @return intervalo positivo entre revisiones de bajas sin confirmación, en milisegundos
   */
  long deletionPollMs();

  /**
   * @return si el job solicita nuevos ciclos para bajas publicadas sin confirmación
   */
  boolean deletionRetryEnabled();

  /**
   * @return cola propia que recibe resultados terminales de miniaturas
   */
  String thumbnailQueue();

  /**
   * @return routing key del resultado terminal de miniatura v1
   */
  String thumbnailRoutingKey();

  /**
   * @return si se habilitan el consumo de eventos y la firma de miniaturas; por defecto, no
   */
  default boolean thumbnailEnabled() {
    return false;
  }
}
