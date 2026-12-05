package com.discordia.bis.application.port.out;

import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;

/** Serializa la entrada durable de validación; no incluye bytes de imagen ni un reclamo. */
public interface ValidationTaskCodec {
  /**
   * @param input entrada válida, con origen exacto y fecha GCS
   * @return JSON interno recuperable, sin token ni configuración de destino
   */
  String encode(ValidateImage input);

  /**
   * @param payload JSON interno persistido por encode
   * @return entrada validada sin reclamo; el ejecutor agrega el vigente
   * @throws com.discordia.bis.application.exception.MessageConflict si los datos son inválidos
   */
  ValidateImage decode(String payload);
}
