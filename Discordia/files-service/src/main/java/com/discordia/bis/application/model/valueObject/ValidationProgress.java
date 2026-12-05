package com.discordia.bis.application.model.valueObject;

/**
 * Indica cómo continuar el procesamiento de una entrega de validación, no si la imagen fue aprobada
 * o rechazada. El receptor Pub/Sub hace ACK ante TERMINAL y NACK ante RETRY; PROCESS es la
 * autorización interna para comenzar el trabajo.
 */
public enum ValidationProgress {
  /**
   * La preparación permite leer e inspeccionar la generación recibida: no encontró un resultado
   * terminado, cancelación, agotamiento ni un backoff todavía vigente. No significa que la imagen
   * sea válida ni reserva en exclusiva toda la validación; otro worker puede procesarla a la vez.
   */
  PROCESS,
  /**
   * La entrega necesita volver a intentarse: sigue vigente el backoff de un fallo técnico, se
   * registró un fallo con presupuesto disponible o no se autorizó una promoción y el estado aún no
   * es terminal. El receptor solicita reentrega mediante NACK; no se duerme el hilo ni se
   * interpreta el fallo como rechazo de contenido.
   */
  RETRY,
  /**
   * No se debe volver a procesar esta entrega y el receptor puede hacer ACK. En el flujo de
   * validación puede significar resultado consolidado (aprobado o rechazado), duplicado de una
   * operación terminada, intento cancelado o agotamiento de los cinco intentos técnicos.
   *
   * <p>El receptor también usa este valor para eventos no pertinentes y mensajes malformados cuyo
   * registro terminal ya se confirmó. No significa «imagen aprobada», «archivo eliminado» ni
   * «evento outbox publicado»; el agotamiento conserva el fallo sin inventar un resultado.
   */
  TERMINAL
}
