package com.discordia.bis.application.model.factory.deletionDelivery;

import com.discordia.bis.application.model.valueObject.DeletionDelivery;
import com.discordia.bis.application.model.valueObject.DeletionObligation;
import com.discordia.bis.application.model.valueObject.DeletionRequest;

/** Construye el recibo de una solicitud numerada, sin modificar la obligación asociada. */
public interface DeletionDeliveryFactory {
  /**
   * @param request solicitud válida
   * @param obligation obligación del mismo deletion_id ya resuelta
   * @return recibo nuevo con ambas identidades; no inserta en la base
   */
  DeletionDelivery fromDeletionRequest(DeletionRequest request, DeletionObligation obligation);
}
