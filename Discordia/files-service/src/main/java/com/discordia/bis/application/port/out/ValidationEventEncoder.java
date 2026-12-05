package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.ValidationEvent;

/** Traduce un resultado al JSON del contrato público; no publica ni persiste. */
public interface ValidationEventEncoder {
  /**
   * @param event evento válido, con identidad y resultado ya decididos
   * @return JSON del contrato de validación, con omisiones y nombres acordados
   */
  String encode(ValidationEvent event);
}
