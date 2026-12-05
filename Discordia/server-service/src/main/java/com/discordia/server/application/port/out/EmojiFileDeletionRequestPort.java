package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.EmojiFileDeletion;

/** Pide al servicio de imágenes que borre los archivos de un emoji. */
public interface EmojiFileDeletionRequestPort {
  /**
   * Encola la solicitud con el número actual de la obligación. Se publica después del commit, así
   * que no sale si la transacción que la registró se deshace.
   */
  void request(EmojiFileDeletion deletion);
}
