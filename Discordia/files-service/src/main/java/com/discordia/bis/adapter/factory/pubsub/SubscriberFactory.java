package com.discordia.bis.adapter.factory.pubsub;

import com.google.cloud.pubsub.v1.MessageReceiver;
import com.google.cloud.pubsub.v1.Subscriber;

/**
 * Construye Subscribers Google acotados; no inicia consumo ni decide ACK. El invocador administra
 * su ciclo de vida.
 */
public interface SubscriberFactory {
  /**
   * Exige receptor no nulo; configura callback, executor, flujo y renovación de ACK. El invocador
   * debe iniciar y detener el Subscriber.
   *
   * @param receiver callback Google no nulo
   * @return Subscriber nuevo sin arrancar
   */
  Subscriber create(MessageReceiver receiver);

  /**
   * Builds a subscriber for a dedicated subscription with the shared transport and flow limits.
   *
   * @param subscription fully qualified Pub/Sub subscription name
   * @param receiver non-null callback to attach
   * @return configured subscriber before startup
   */
  Subscriber create(String subscription, MessageReceiver receiver);
}
