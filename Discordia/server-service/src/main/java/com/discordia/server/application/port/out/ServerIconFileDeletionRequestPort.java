package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.ServerIconFileDeletion;

/** Pide al servicio de imágenes borrar los archivos de un intento de ícono (vía outbox). */
public interface ServerIconFileDeletionRequestPort {
  void request(ServerIconFileDeletion deletion);
}
