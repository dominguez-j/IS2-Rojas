package com.discordia.bis.application.usecase.deletion.replayOrEnqueueDeletion;

import com.discordia.bis.application.result.ReplayOrEnqueueDeletionResult;

/** Decide replay o nuevo ciclo de trabajo dentro de la transacción de admisión de la baja. */
public interface ReplayOrEnqueueDeletionUseCase {
  /**
   * @param replayOrEnqueueDeletion solicitud admitida, obligación bloqueada y número anterior
   * @return si creó un ciclo de borrado; replay conserva la identidad del resultado previo
   */
  ReplayOrEnqueueDeletionResult handle(ReplayOrEnqueueDeletion replayOrEnqueueDeletion);
}
