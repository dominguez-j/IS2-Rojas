package com.discordia.bis.application.usecase.task.dispatchBrokerTask;

import java.util.UUID;

/** Solicita un despertar local tras la admisión durable. */
public interface WakeBrokerTaskUseCase {
  /**
   * @param taskId identidad durable de la tarea cuya señal se solicita
   */
  void handle(UUID taskId);
}
