package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.SourceImage;
import com.discordia.bis.domain.model.ImageValidation;
import com.discordia.bis.domain.model.valueObject.UploadKind;

/**
 * Puerto de tamaño, firma, estructura y cabeceras según las reglas de cada tipo de carga. Sin
 * raster completo, antivirus o integraciones.
 */
public interface ImageInspector {
  /**
   * Comprueba contenido en memoria; los bytes pueden estar vacíos si el tamaño ya es inadmisible.
   * Devuelve rechazo ante negativo concluyente, sin convertir fallas técnicas en rechazo.
   *
   * @param source origen no nulo de la operación
   * @param kind tipo de la carga, no nulo; define formatos y tamaño admitidos
   * @return aprobación o rechazo con tamaño y motivo pertinente
   */
  ImageValidation inspect(SourceImage source, UploadKind kind);
}
