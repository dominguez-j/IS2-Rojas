package com.discordia.bis.application.usecase.deletion.transactionallyFindDeletionWork;

import com.discordia.bis.application.query.deletion.findDeletionWork.FindDeletionWork;
import com.discordia.bis.application.result.DeletionWorkResult;

/** Obtiene la autorización durable en una transacción corta, que termina antes de GCS. */
public interface TransactionallyFindDeletionWorkUseCase {
  /**
   * @param findDeletionWork reclamo no nulo con token y payload válidos
   * @return trabajo autorizado o vacío si perdió el reclamo; no renueva la reserva
   * @throws com.discordia.bis.application.exception.PersistenceFailure ante fallo técnico de base
   */
  DeletionWorkResult handle(FindDeletionWork findDeletionWork);
}
