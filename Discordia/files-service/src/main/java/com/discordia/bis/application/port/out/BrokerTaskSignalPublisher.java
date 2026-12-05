package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import java.time.Duration;
import java.util.UUID;

/** Publica señales persistentes para ejecutar tareas por identidad. */
public interface BrokerTaskSignalPublisher {
  /**
   * Espera el confirm de la señal con la identidad durable de la tarea.
   *
   * @param flow grupo que determina el destino interno
   * @param taskId identidad no nula de la tarea
   * @param delay demora no negativa hasta la entrega
   * @throws RuntimeException si no se puede confirmar el envío
   */
  void publishTaskSignal(BrokerTaskFlow flow, UUID taskId, Duration delay);
}
