package com.discordia.server.application.usecase.server;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.port.out.ServerDeletionJobPort;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class ServerDeletionLeaseRenewerTest {

  private static final Instant NOW = Instant.parse("2026-10-19T12:00:00Z");
  private static final Instant LEASE_UNTIL = NOW.plusMillis(30_000);
  private static final long LEASE_DURATION_MS = 30_000;

  private ServerDeletionJobPort jobs;
  private ServerDeletionLeaseRegistry registry;
  private ServerDeletionLeaseRenewer renewer;

  @BeforeEach
  void setUp() {
    jobs = Mockito.mock(ServerDeletionJobPort.class);
    registry = Mockito.mock(ServerDeletionLeaseRegistry.class);
    renewer =
        new ServerDeletionLeaseRenewer(
            jobs, registry, Clock.fixed(NOW, ZoneOffset.UTC), LEASE_DURATION_MS);
  }

  @Test
  void renewsEveryActiveClaim() {
    ServerDeletionLeaseRegistry.Claim first =
        new ServerDeletionLeaseRegistry.Claim(UUID.randomUUID(), UUID.randomUUID());
    ServerDeletionLeaseRegistry.Claim second =
        new ServerDeletionLeaseRegistry.Claim(UUID.randomUUID(), UUID.randomUUID());
    when(registry.activeClaims()).thenReturn(List.of(first, second));
    when(jobs.renewLease(first.jobId(), first.claimToken(), LEASE_UNTIL)).thenReturn(true);
    when(jobs.renewLease(second.jobId(), second.claimToken(), LEASE_UNTIL)).thenReturn(true);

    renewer.renewActiveLeases();

    verify(jobs).renewLease(first.jobId(), first.claimToken(), LEASE_UNTIL);
    verify(jobs).renewLease(second.jobId(), second.claimToken(), LEASE_UNTIL);
  }

  @Test
  void unregistersClaimsWhoseLeaseWasLost() {
    ServerDeletionLeaseRegistry.Claim claim =
        new ServerDeletionLeaseRegistry.Claim(UUID.randomUUID(), UUID.randomUUID());
    when(registry.activeClaims()).thenReturn(List.of(claim));
    when(jobs.renewLease(claim.jobId(), claim.claimToken(), LEASE_UNTIL)).thenReturn(false);

    renewer.renewActiveLeases();

    verify(registry).unregister(claim.jobId());
  }
}
