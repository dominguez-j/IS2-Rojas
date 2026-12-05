package com.discordia.bis.application.usecase.deletion.completeDeletionReceipts;

import java.util.UUID;

/** Completa los recibos admitidos de una obligación; participa en su transacción de cierre. */
public interface CompleteDeletionReceiptsUseCase {
  /**
   * @param deletionId obligación no nula cuya limpieza ya terminó; no hace ACK al broker
   */
  void handle(UUID deletionId);
}
