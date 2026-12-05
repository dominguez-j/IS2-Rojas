package com.discordia.bis.adapter.out.scheduled;

import java.util.UUID;

/** Aviso local de una tarea insertada en la transacción de admisión. */
public interface TaskAdmissionEvent {
  /**
   * @return identidad de la tarea durable al confirmar la transacción
   */
  UUID taskId();
}
