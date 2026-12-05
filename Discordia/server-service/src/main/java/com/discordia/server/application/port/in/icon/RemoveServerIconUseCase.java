package com.discordia.server.application.port.in.icon;

import java.util.UUID;

public interface RemoveServerIconUseCase {
  void execute(UUID serverId, String requesterUsername);
}
