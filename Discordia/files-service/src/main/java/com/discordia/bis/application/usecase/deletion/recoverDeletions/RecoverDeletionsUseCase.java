package com.discordia.bis.application.usecase.deletion.recoverDeletions;

/** Expone la operación durable de recoverDeletions sin ejecutar GCS. */
public interface RecoverDeletionsUseCase {
  /**
   * @param input entrada válida de la operación
   * @return resultado de la operación confirmada
   */
  int handle(int input);
}
