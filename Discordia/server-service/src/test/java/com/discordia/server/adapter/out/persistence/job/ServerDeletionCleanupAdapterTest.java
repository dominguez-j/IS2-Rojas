package com.discordia.server.adapter.out.persistence.job;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.adapter.out.persistence.server.ServerRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ServerDeletionCleanupAdapterTest {

  @Mock private ServerRepository servers;

  @InjectMocks private ServerDeletionCleanupAdapter adapter;

  @Test
  void hardDeletesTheServerAndLetsCascadesRemoveChildren() {
    UUID serverId = UUID.randomUUID();
    when(servers.hardDeleteByServerId(serverId)).thenReturn(1);

    adapter.hardDeleteServer(serverId);

    verify(servers).hardDeleteByServerId(serverId);
  }

  @Test
  void treatsAnAlreadyDeletedServerAsSuccess() {
    UUID serverId = UUID.randomUUID();
    when(servers.hardDeleteByServerId(serverId)).thenReturn(0);

    adapter.hardDeleteServer(serverId);

    verify(servers).hardDeleteByServerId(serverId);
  }
}
