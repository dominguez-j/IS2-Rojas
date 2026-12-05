package com.discordia.bis.application.usecase.task.dispatchBrokerTask;

import java.util.UUID;

/** Coordina el reclamo por identidad y el destino de la entrega. */
public interface ExecuteBrokerTaskUseCase {
  /**
   * Con un permiso local reservado, ejecuta la tarea o confirma la señal diferida.
   *
   * @param taskId identidad durable de la tarea
   * @throws RuntimeException si falla la ejecución o la confirmación de la señal sucesora
   */
  void handle(UUID taskId);
}
