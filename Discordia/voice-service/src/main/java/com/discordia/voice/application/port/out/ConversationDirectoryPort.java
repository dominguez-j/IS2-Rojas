package com.discordia.voice.application.port.out;

import com.discordia.voice.domain.exception.ConversationNotFoundException;
import java.util.UUID;

/**
 * Lo que el servicio de voz necesita saber de messaging-service, dueño de las conversaciones
 * directas.
 */
public interface ConversationDirectoryPort {

  /**
   * Username del otro participante de la conversación directa, consultado con el token del propio
   * usuario.
   *
   * @throws ConversationNotFoundException si la conversación no existe o el usuario no participa
   */
  String peerOf(UUID conversationId, String accessToken);
}
