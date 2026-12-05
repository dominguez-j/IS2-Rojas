package com.discordia.bis.application.query.deletion.getDeletionEventKey;

import java.util.UUID;

/** Construye la clave de recibo inbox, sin consultar ni modificar la base. */
public interface GetDeletionEventKeyHandler {
  /**
   * @param deletionEventId evento no nulo recibido
   * @return deletion:event: seguido del event_id
   */
  String handle(UUID deletionEventId);
}
