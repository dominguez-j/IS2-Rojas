package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.ThumbnailJob;
import java.util.Optional;
import java.util.UUID;

/** Persistencia de un derivado por upload; el caso de uso conserva el control y la transacción. */
public interface ThumbnailRepository {
  /**
   * @param uploadId identidad no nula @return trabajo durable o vacío; no bloquea el upload
   */
  Optional<ThumbnailJob> find(UUID uploadId);

  /**
   * @param job trabajo inicial válido @return si insertó; duplicado conserva el registro; requiere
   *     transacción
   */
  boolean insertIfAbsent(ThumbnailJob job);

  /**
   * @param job transición válida bajo control del upload; requiere transacción; falla si no existe
   */
  void save(ThumbnailJob job);
}
