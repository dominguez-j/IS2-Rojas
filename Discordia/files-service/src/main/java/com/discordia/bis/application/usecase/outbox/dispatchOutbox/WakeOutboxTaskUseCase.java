package com.discordia.bis.application.usecase.outbox.dispatchOutbox;

import java.util.UUID;

/** Solicita publicar una tarea de outbox ya admitida. */
@FunctionalInterface
public interface WakeOutboxTaskUseCase {
  /**
   * @param taskId identidad durable cuya publicación se solicita
   */
  void handle(UUID taskId);
}
