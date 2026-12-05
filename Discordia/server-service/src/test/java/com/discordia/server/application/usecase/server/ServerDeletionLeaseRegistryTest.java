package com.discordia.server.application.usecase.server;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class ServerDeletionLeaseRegistryTest {

  private final ServerDeletionLeaseRegistry registry = new ServerDeletionLeaseRegistry();

  @Test
  void registersAndUnregistersActiveClaims() {
    UUID jobId = UUID.randomUUID();
    UUID token = UUID.randomUUID();

    registry.register(jobId, token);

    assertThat(registry.activeClaims())
        .containsExactly(new ServerDeletionLeaseRegistry.Claim(jobId, token));

    registry.unregister(jobId);

    assertThat(registry.activeClaims()).isEmpty();
  }
}
