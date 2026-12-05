package com.discordia.bis.application.command.promotion.cleanPromotions;

import java.util.UUID;

/** Registra que las promociones de una carga cancelada ya fueron limpiadas. */
public interface CleanPromotionsHandler {
  /**
   * @param uploadId carga bloqueada tras limpieza GCS; requiere transacción, no ejecuta I/O
   */
  void handle(UUID uploadId);
}
