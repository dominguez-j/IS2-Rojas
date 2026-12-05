package com.discordia.server.application.port.out;

import java.util.UUID;

public interface ServerDeletionCleanupPort {

  void hardDeleteServer(UUID serverId);
}
