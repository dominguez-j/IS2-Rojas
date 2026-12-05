package com.discordia.bis.application.query.deletion.findDeletionWork;

import com.discordia.bis.application.result.DeletionWorkResult;

/** Query de obligación, sin escrituras. */
public interface FindDeletionWorkHandler {
  /**
   * Busca obligación con fecha cumplida y token/plazo vigentes.
   *
   * @param command entrada validada de la operación, no nula
   * @return trabajo opcional
   */
  DeletionWorkResult handle(FindDeletionWork command);
}
