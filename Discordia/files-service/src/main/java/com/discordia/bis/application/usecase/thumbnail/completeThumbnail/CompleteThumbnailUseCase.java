package com.discordia.bis.application.usecase.thumbnail.completeThumbnail;

import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.result.MutationResult;

/**
 * Consolida generación, resultado, outbox y cierre en un commit con token vigente. @param claim
 * reclamo @param output salida comprobada @return si confirmó; vacío lógico ante pérdida de
 * autoridad
 */
public interface CompleteThumbnailUseCase {
  /**
   * Consolida generación, resultado, outbox y cierre en un commit con token vigente. @param claim
   * reclamo @param output salida comprobada @return si confirmó; vacío lógico ante pérdida de
   * autoridad Requiere entradas válidas; falla con RuntimeException ante invariantes o
   * persistencia.
   */
  MutationResult handle(TaskClaim claim, ThumbnailOutput output);
}
