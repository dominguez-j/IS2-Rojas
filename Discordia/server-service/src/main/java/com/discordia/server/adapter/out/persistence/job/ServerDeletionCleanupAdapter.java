package com.discordia.server.adapter.out.persistence.job;

import com.discordia.server.adapter.out.persistence.server.ServerRepository;
import com.discordia.server.application.port.out.ServerDeletionCleanupPort;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class ServerDeletionCleanupAdapter implements ServerDeletionCleanupPort {

  private final ServerRepository servers;

  @Override
  public void hardDeleteServer(UUID serverId) {
    int deleted = servers.hardDeleteByServerId(serverId);
    log.info(
        "server_deletion_hard_delete_completed serverId={} deletedServers={}", serverId, deleted);
  }
}
