package com.discordia.bis.application.usecase.thumbnail.recordThumbnailFailure;

import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.result.MutationResult;
import java.util.Optional;

/**
 * Registra fallo técnico o terminal; al agotar cinco intentos notifica sin reactivar. @param claim
 * reclamo @param permanentReason vacío para error técnico @return si cambió estado durable
 */
public interface RecordThumbnailFailureUseCase {
  /**
   * Registra fallo técnico o terminal; al agotar cinco intentos notifica sin reactivar. @param
   * claim reclamo @param permanentReason vacío para error técnico @return si cambió estado durable
   * Requiere entradas válidas; falla con RuntimeException ante invariantes o persistencia.
   */
  MutationResult handle(TaskClaim claim, Optional<String> permanentReason);
}
