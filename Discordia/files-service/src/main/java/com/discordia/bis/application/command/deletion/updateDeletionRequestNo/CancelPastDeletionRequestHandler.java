package com.discordia.bis.application.command.deletion.updateDeletionRequestNo;

import com.discordia.bis.application.result.CancelPastDeletionRequestResult;

/** Cancela el recibo de una solicitud anterior al último número admitido; no cancela la baja. */
public interface CancelPastDeletionRequestHandler {
  /**
   * @param updateDeletionRequest solicitud y número anterior bajo el lock de carga y transacción
   * @return si era anterior y su inbox quedó CANCELLED
   */
  CancelPastDeletionRequestResult handle(CancelPastDeletionRequest updateDeletionRequest);
}
