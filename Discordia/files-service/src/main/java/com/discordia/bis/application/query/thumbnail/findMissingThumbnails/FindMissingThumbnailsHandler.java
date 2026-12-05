package com.discordia.bis.application.query.thumbnail.findMissingThumbnails;

import com.discordia.bis.application.model.valueObject.ThumbnailAdmission;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Consulta paginada de originales aprobados elegibles para admisión de TN. */
public interface FindMissingThumbnailsHandler {
  /**
   * @param after cursor exclusivo; vacío inicia
   * @param limit máximo positivo por página
   * @return candidatos ordenados; la admisión debe revalidarlos bajo lock
   */
  List<ThumbnailAdmission> handle(Optional<UUID> after, int limit);
}
