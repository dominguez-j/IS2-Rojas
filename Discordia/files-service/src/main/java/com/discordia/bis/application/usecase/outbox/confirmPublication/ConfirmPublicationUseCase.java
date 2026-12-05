package com.discordia.bis.application.usecase.outbox.confirmPublication;

import com.discordia.bis.application.command.outbox.confirmPublication.ConfirmPublication;
import com.discordia.bis.application.model.valueObject.PendingEvent;
import com.discordia.bis.application.result.MutationResult;
import java.util.Optional;

/** Confirmación y log con wrapper transaccional corto, sin broker dentro. */
public interface ConfirmPublicationUseCase {
  /**
   * Exige envío confirmado sin retorno y Optional no nulo. Confirma tarea/outbox por token;
   * solicita log si había evento y actualización, diferido hasta commit.
   *
   * @param input entrada validada de la operación, no nula
   * @param event evento persistido; si es Optional, contenedor no nulo
   * @return si aplicó confirmación
   */
  MutationResult handle(ConfirmPublication input, Optional<PendingEvent> event);
}
