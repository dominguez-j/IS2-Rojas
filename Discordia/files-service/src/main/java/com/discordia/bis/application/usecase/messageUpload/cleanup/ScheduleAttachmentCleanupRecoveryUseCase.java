package com.discordia.bis.application.usecase.messageUpload.cleanup;

import com.discordia.bis.application.port.out.PeriodicScheduler;

/** Programa la recuperación periódica independiente del broker. */
public interface ScheduleAttachmentCleanupRecoveryUseCase {
  /**
   * @param trigger callback breve que delega el barrido a su ejecutor
   * @return registro cancelable propiedad del invocador
   */
  PeriodicScheduler.Registration handle(Runnable trigger);
}
