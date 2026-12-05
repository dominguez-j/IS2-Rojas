package com.discordia.bis.application.query.deletion.createWorkFromObligation;

import com.discordia.bis.application.model.valueObject.DeletionObligation;
import com.discordia.bis.application.model.valueObject.DeletionWork;

/** Reconstruye ubicaciones de una baja desde la familia persistida y promociones registradas. */
public interface CreateWorkFromObligationHandler {
  /**
   * @param deletionObligation obligación no nula con ubicaciones JSON válidas
   * @return trabajo sin ubicaciones duplicadas; no autoriza GCS sin verificar antes el reclamo
   */
  DeletionWork handle(DeletionObligation deletionObligation);
}
