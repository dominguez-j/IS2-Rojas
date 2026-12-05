package com.discordia.bis.application.command.deletion.recordDeletionDelivery;

import com.discordia.bis.application.result.RecordDeletionDeliveryResult;

/** Registra conjuntamente recibo numerado e inbox dentro de la transacción de admisión. */
public interface RecordDeletionDeliveryHandler {
  /**
   * @param recordDeletionDelivery solicitud validada y obligación asociada bloqueada
   * @return si registró la entrega; false para un duplicado idéntico
   * @throws com.discordia.bis.application.exception.MessageConflict ante identidad contradictoria
   */
  RecordDeletionDeliveryResult handle(RecordDeletionDelivery recordDeletionDelivery);
}
