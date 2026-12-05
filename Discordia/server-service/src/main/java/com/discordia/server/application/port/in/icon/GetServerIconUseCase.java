package com.discordia.server.application.port.in.icon;

import com.discordia.server.application.result.icon.ServerIconView;
import java.util.Optional;
import java.util.UUID;

public interface GetServerIconUseCase {
  Optional<ServerIconView> execute(UUID serverId, String requesterUsername);
}
