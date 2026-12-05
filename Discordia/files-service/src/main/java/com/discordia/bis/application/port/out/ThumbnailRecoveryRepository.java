package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.ThumbnailAdmission;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Lectura de aprobaciones con copia registrada que carecen de snapshot y tarea de TN. */
public interface ThumbnailRecoveryRepository {
  /**
   * @param after cursor exclusivo por UUID; vacío inicia el recorrido
   * @param limit tamaño positivo del lote
   * @return fuentes de uploads no cancelados, ordenados por UUID, sin locks ni I/O GCS
   */
  List<ThumbnailAdmission> findCandidates(Optional<UUID> after, int limit);

  /**
   * Relee elegibilidad bajo el lock de upload adquirido por el usecase.
   *
   * @param uploadId upload no nulo
   * @return fuentes de aprobación con copia exacta y sin trabajo previo, o vacío
   */
  Optional<ThumbnailAdmission> findCandidate(UUID uploadId);
}
