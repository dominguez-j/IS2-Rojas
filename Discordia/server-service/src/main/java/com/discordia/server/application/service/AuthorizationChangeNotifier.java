package com.discordia.server.application.service;

import com.discordia.server.application.event.AuthorizationChangeReason;
import com.discordia.server.application.port.out.AuthorizationChangeEventPort;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.domain.model.Channel;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Traduce un cambio de dominio a las coordenadas de caché que Messaging puede invalidar.
 *
 * <p>Los cambios de rol, palabras bloqueadas o propiedad afectan a todos los canales del servidor,
 * así que se listan sus identificadores. Los cambios de membresía, rol asignado o silencio afectan
 * solo a un usuario. Los cambios de un canal se identifican por su servidor y su identificador.
 */
@Service
public class AuthorizationChangeNotifier {

  private final ChannelRepositoryPort channels;
  private final AuthorizationChangeEventPort events;

  public AuthorizationChangeNotifier(
      ChannelRepositoryPort channels, AuthorizationChangeEventPort events) {
    this.channels = channels;
    this.events = events;
  }

  public void serverChanged(UUID serverId, AuthorizationChangeReason reason) {
    List<UUID> channelIds =
        channels.findByServerId(serverId).stream().map(Channel::channelId).toList();
    events.authorizationChanged(serverId, channelIds, List.of(), reason);
  }

  public void userChanged(UUID serverId, String username, AuthorizationChangeReason reason) {
    events.authorizationChanged(serverId, List.of(), List.of(username), reason);
  }

  public void channelChanged(UUID serverId, UUID channelId, AuthorizationChangeReason reason) {
    events.authorizationChanged(serverId, List.of(channelId), List.of(), reason);
  }
}
