package com.discordia.bis.application.usecase.validation.validateImage;

import com.discordia.bis.application.result.ValidationResult;

/** Valida una generación reclamada y consolida resultado y tarea de forma durable. */
public interface ValidateImageUseCase {
  /**
   * Prepara la carga, lee su generación exacta y comprueba el contenido. Si aprueba, registra la
   * promoción antes de copiar y guarda la generación resultante. GCS y la inspección quedan fuera
   * de transacción; FinalizeValidationUseCase consolida resultado, cierre de tarea, inbox y outbox
   * juntos con reclamo vigente. Pub/Sub confirma la admisión, fuera de este flujo.
   *
   * @param validationRequest carga validada con reclamo, generación e identidad de entrega
   * @return el progreso de prepare si no es PROCESS, sin leer GCS; TERMINAL tras la finalización,
   *     incluso si no creó otro resultado porque encontró cancelación/duplicado/agotamiento; RETRY
   *     si se negó la promoción y la reconsulta no es terminal; ante un fallo durante
   *     inspección/promoción/finalización, el progreso que devuelve failed. Nunca devuelve PROCESS
   * @throws RuntimeException si no se puede preparar o registrar el fallo durable; los fallos de
   *     prepare ocurren antes del bloque que registra fallos técnicos y no incrementan su contador
   */
  ValidationResult handle(ValidateImage validationRequest);
}
