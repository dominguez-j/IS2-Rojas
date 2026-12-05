package com.discordia.server.application.port.out;

import java.util.UUID;

/** Puerto para solicitar la eliminaci\u00f3n de un mensaje a Messaging Service. */
public interface MessageDeletionPort {

  /**
   * Solicita la eliminaci\u00f3n l\u00f3gica de un mensaje.
   *
   * @param messageId el ID del mensaje a eliminar
   * @param channelId el ID del canal al que pertenece el mensaje
   * @param requesterUsername el username del moderador que solicita la eliminaci\u00f3n
   * @return true si el mensaje fue eliminado, false si no exist\u00eda
   */
  boolean deleteMessage(UUID messageId, UUID channelId, String requesterUsername);
}
