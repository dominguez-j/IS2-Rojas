package com.discordia.bis.application.usecase.validation.executeValidation;

import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.result.ValidationResult;

/** Ejecuta la entrada durable solo si conserva el reclamo. */
public interface ExecuteValidationUseCase {
  /**
   * Ejecuta la entrada durable solo si conserva el reclamo.
   *
   * @param input entrada válida no nula
   * @return resultado de la operación; no ejecuta ACK
   * @throws RuntimeException si falla la persistencia o la coordinación
   */
  ValidationResult handle(TaskClaim input);
}
