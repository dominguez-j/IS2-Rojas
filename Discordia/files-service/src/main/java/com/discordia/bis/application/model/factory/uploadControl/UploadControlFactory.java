package com.discordia.bis.application.model.factory.uploadControl;

import com.discordia.bis.application.model.valueObject.UploadControl;
import java.util.UUID;

/** Construye el control de una carga aún desconocida, sin inventar origen o generación. */
public interface UploadControlFactory {
  /**
   * @param uploadId identidad no nula y no reutilizable
   * @return control sin origen; el repositorio registra la cancelación al insertarlo
   */
  UploadControl empty(UUID uploadId);
}
