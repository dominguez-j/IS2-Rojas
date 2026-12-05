package com.discordia.server.adapter.out.persistence.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.result.server.ServerDeletionJob;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ServerDeletionJobRepositoryAdapterTest {

  private static final Instant NOW = Instant.parse("2026-10-19T12:00:00Z");
  private static final Instant LEASE_UNTIL = NOW.plusSeconds(30);

  @Mock private ServerDeletionJobRepository repository;

  @InjectMocks private ServerDeletionJobRepositoryAdapter adapter;

  @Test
  void doesNotEnqueueTheSameServerTwice() {
    UUID serverId = UUID.randomUUID();
    when(repository.existsByServerId(serverId)).thenReturn(true);

    adapter.enqueue(serverId, "mateo", NOW);

    verify(repository, org.mockito.Mockito.never()).save(any());
  }

  @Test
  void claimsJobsWithATokenAndLease() {
    ServerDeletionJobEntity entity =
        new ServerDeletionJobEntity(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "mateo",
            NOW.minusSeconds(10),
            ServerDeletionJobStatus.PENDING,
            null,
            null,
            null,
            0);
    when(repository.findClaimable(NOW, 5)).thenReturn(List.of(entity));

    List<ServerDeletionJob> claimed = adapter.claimBatch(5, NOW, LEASE_UNTIL);

    assertThat(claimed).hasSize(1);
    assertThat(claimed.getFirst().serverId()).isEqualTo(entity.getServerId());
    assertThat(claimed.getFirst().claimToken()).isEqualTo(entity.getOwnerToken());
    assertThat(entity.getStatus()).isEqualTo(ServerDeletionJobStatus.PROCESSING);
    assertThat(entity.getLeaseExpiresAt()).isEqualTo(LEASE_UNTIL);
    assertThat(entity.getAttempts()).isEqualTo(1);
  }

  @Test
  void reportsWhetherTheTokenStillOwnsTheJob() {
    UUID jobId = UUID.randomUUID();
    UUID token = UUID.randomUUID();
    when(repository.renewLease(jobId, token, LEASE_UNTIL, ServerDeletionJobStatus.PROCESSING))
        .thenReturn(1);
    when(repository.markCompleted(
            jobId,
            token,
            NOW,
            ServerDeletionJobStatus.PROCESSING,
            ServerDeletionJobStatus.COMPLETED))
        .thenReturn(0);

    assertThat(adapter.renewLease(jobId, token, LEASE_UNTIL)).isTrue();
    assertThat(adapter.markCompleted(jobId, token, NOW)).isFalse();
  }
}
