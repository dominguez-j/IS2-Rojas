package com.discordia.voice.application.port.out;

import com.discordia.voice.domain.exception.NotServerMemberException;
import java.util.List;
import java.util.UUID;

/** Lo que el servicio de voz necesita saber de server-service, dueño de servidores y canales. */
public interface ServerDirectoryPort {

  /**
   * Canales de voz del servidor, consultados con el token del propio usuario.
   *
   * @throws NotServerMemberException si el usuario no es miembro del servidor
   */
  List<UUID> voiceChannelIds(UUID serverId, String accessToken);
}
