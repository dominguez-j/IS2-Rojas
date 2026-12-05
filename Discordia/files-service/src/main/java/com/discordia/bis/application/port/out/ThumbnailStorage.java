package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.ThumbnailContent;
import com.discordia.bis.application.model.valueObject.ThumbnailJob;
import com.discordia.bis.application.model.valueObject.ThumbnailOutput;
import java.util.Optional;

/** I/O GCS fuera de transacciones; recuperación exacta y escritura exclusiva con procedencia. */
public interface ThumbnailStorage {
  /**
   * @param job trabajo autorizado @return salida existente comprobada o vacío; procedencia distinta
   *     falla
   */
  Optional<ThumbnailOutput> find(ThumbnailJob job);

  /**
   * @param job intención durable autorizada @param content salida acotada @return generación creada
   *     o recuperada tras 412; nunca reemplaza fences
   */
  ThumbnailOutput write(ThumbnailJob job, ThumbnailContent content);
}
