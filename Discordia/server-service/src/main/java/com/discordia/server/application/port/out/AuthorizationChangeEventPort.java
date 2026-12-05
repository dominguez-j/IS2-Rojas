package com.discordia.server.application.port.out;

import com.discordia.server.application.event.AuthorizationChangeReason;
import java.util.List;
import java.util.UUID;

/** Notifica a Messaging qué autorizaciones cacheadas quedaron viejas. */
public interface AuthorizationChangeEventPort {

  void authorizationChanged(
      UUID serverId,
      List<UUID> channelIds,
      List<String> usernames,
      AuthorizationChangeReason reason);
}
