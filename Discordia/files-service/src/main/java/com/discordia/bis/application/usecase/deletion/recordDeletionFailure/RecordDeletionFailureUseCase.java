package com.discordia.bis.application.usecase.deletion.recordDeletionFailure;

import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.result.DeletionFailureResult;

/** Consolida fallo, backoff y eventual agotamiento de la baja en una única transacción. */
public interface RecordDeletionFailureUseCase {
  /**
   * @param taskClaim reclamo fallido no nulo
   * @return si conservaba la reserva y registró el fallo, y si alcanzó el quinto intento
   * @throws com.discordia.bis.application.exception.PersistenceFailure si no pudo consolidar
   */
  DeletionFailureResult handle(TaskClaim taskClaim);
}
