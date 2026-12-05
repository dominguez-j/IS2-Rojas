package com.discordia.bis.application.usecase.deletion.admitDeletion;

import com.discordia.bis.application.model.valueObject.DeletionRequest;
import com.discordia.bis.application.result.DeletionAdmissionResult;

/** Guarda la admisión durable de una baja antes de que el receptor confirme el mensaje. */
public interface AdmitDeletionUseCase {
  /**
   * Guarda la admisión durable de una baja antes de que el receptor confirme el mensaje. La
   * persistencia confirma una operación lógica en una transacción corta.
   *
   * @param deletionRequest solicitud validada con identidades, versiones y plazo de baja
   * @return admisión nueva o duplicada, sin reiniciar contadores
   * @throws RuntimeException si falla la persistencia; el receptor no debe confirmar éxito
   */
  DeletionAdmissionResult handle(DeletionRequest deletionRequest);
}
