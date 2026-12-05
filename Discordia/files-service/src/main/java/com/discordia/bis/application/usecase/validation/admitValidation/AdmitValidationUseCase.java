package com.discordia.bis.application.usecase.validation.admitValidation;

import com.discordia.bis.application.result.ValidationAdmissionResult;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;

/** Admite inbox y tarea juntos antes del ACK, sin acceder a GCS. */
public interface AdmitValidationUseCase {
  /**
   * Admite inbox y tarea juntos antes del ACK, sin acceder a GCS.
   *
   * @param input entrada válida no nula
   * @return resultado de la operación; no ejecuta ACK
   * @throws RuntimeException si falla la persistencia o la coordinación
   */
  ValidationAdmissionResult handle(ValidateImage input);
}
