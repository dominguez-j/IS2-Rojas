package com.discordia.bis.application.model.factory.validationInbox;

import com.discordia.bis.application.model.valueObject.InboxEntry;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import java.time.Instant;

/** Crea un recibo de validación candidato, sin insertarlo ni reservar trabajo. */
public interface ValidationInboxFactory {
  /**
   * @param input solicitud válida
   * @param now reloj durable
   * @return candidato FAILED con cero fallos; el llamador elige su estado antes de persistir
   */
  InboxEntry create(ValidateImage input, Instant now);
}
