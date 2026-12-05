package com.discordia.bis.application.query.deletion.findObjectLocationFamily;

import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.util.UUID;

/** Resuelve la familia interna conocida de una carga al admitir una obligación nueva. */
public interface FindObjectLocationFamily {
  /**
   * @param uploadId identidad no nula y no reutilizable de carga
   * @param kind tipo de carga que fija las claves de la familia, no nulo
   * @return JSON de ubicaciones configuradas y registradas, sin escribir ni consultar GCS
   * @throws com.discordia.bis.application.exception.MessageConflict si la carga ya registrada
   *     pertenece a otro tipo: una baja de emoji no puede alcanzar un avatar, ni al revés
   */
  String execute(UUID uploadId, UploadKind kind);
}
