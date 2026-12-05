package com.discordia.bis.application.model.factory.deletionObligation;

import com.discordia.bis.application.model.valueObject.DeletionObligation;
import com.discordia.bis.application.model.valueObject.DeletionRequestState;

/** Copias inmutables de obligaciones; preserva identidad, fechas y ubicaciones, sin persistir. */
public interface DeletionObligationFactory {
  /**
   * @param request obligación no nula
   * @param requestNo número válido ya admitido bajo lock
   * @return copia con el número indicado y los demás datos conservados
   */
  DeletionObligation fromObligationWithRequestNo(DeletionObligation request, long requestNo);

  /**
   * @param request obligación no nula
   * @param state estado de coordinación elegido por el caso de uso
   * @return copia con el estado indicado; no valida una transición persistida
   */
  DeletionObligation fromObligationWithState(
      DeletionObligation request, DeletionRequestState state);
}
