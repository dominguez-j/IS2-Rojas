package com.discordia.bis.application.factory.validation;

import com.discordia.bis.application.model.valueObject.ValidationEvent;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import com.discordia.bis.domain.model.ImageValidation;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.time.Instant;
import java.util.Optional;

/**
 * Construye resultados asincrónicos de contenido; el repositorio debe persistir su identidad antes
 * de publicarlos.
 */
public interface ValidationEventFactory {
  /**
   * Exige datos no nulos, destino presente para aprobación y ausente para rechazo. Genera UUID
   * nuevo y fecha a microsegundos; no usar para republicar un evento existente.
   *
   * @param command entrada validada de la operación, no nula
   * @param result resultado de contenido no nulo
   * @param destination Optional no nulo; presente para aprobación y vacío para rechazo
   * @param validatedAt instante UTC no nulo del resultado, normalizado a microsegundos
   * @return AvatarValidationCompleted.v1 listo para persistir
   */
  ValidationEvent create(
      ValidateImage command,
      ImageValidation result,
      Optional<ObjectVersion> destination,
      Instant validatedAt);
}
