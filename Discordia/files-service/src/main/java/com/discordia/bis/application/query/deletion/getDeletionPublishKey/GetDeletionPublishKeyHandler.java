package com.discordia.bis.application.query.deletion.getDeletionPublishKey;

import java.util.UUID;

/** Construye la clave del resultado outbox, independiente del recibo de transporte. */
public interface GetDeletionPublishKeyHandler {
  /**
   * @param deletionId obligación no nula
   * @return deletion: seguido del deletion_id; no tiene efectos de persistencia
   */
  String handle(UUID deletionId);
}
