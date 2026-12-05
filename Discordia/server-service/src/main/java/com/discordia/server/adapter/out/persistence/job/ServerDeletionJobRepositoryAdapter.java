package com.discordia.server.adapter.out.persistence.job;

import com.discordia.server.application.port.out.ServerDeletionJobPort;
import com.discordia.server.application.result.server.ServerDeletionJob;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class ServerDeletionJobRepositoryAdapter implements ServerDeletionJobPort {

  private final ServerDeletionJobRepository repository;

  @Override
  public void enqueue(UUID serverId, String requestedBy, Instant requestedAt) {
    if (repository.existsByServerId(serverId)) {
      return;
    }

    repository.save(
        new ServerDeletionJobEntity(
            UUID.randomUUID(),
            serverId,
            requestedBy,
            requestedAt,
            ServerDeletionJobStatus.PENDING,
            null,
            null,
            null,
            0));
  }

  @Override
  @Transactional
  public List<ServerDeletionJob> claimBatch(int batchSize, Instant now, Instant leaseUntil) {
    if (batchSize <= 0) {
      return List.of();
    }

    return repository.findClaimable(now, batchSize).stream()
        .map(
            entity -> {
              UUID claimToken = UUID.randomUUID();
              entity.setStatus(ServerDeletionJobStatus.PROCESSING);
              entity.setOwnerToken(claimToken);
              entity.setLeaseExpiresAt(leaseUntil);
              entity.setAttempts(entity.getAttempts() + 1);
              return new ServerDeletionJob(
                  entity.getJobId(),
                  entity.getServerId(),
                  entity.getRequestedBy(),
                  entity.getRequestedAt(),
                  claimToken,
                  entity.getAttempts());
            })
        .toList();
  }

  @Override
  @Transactional
  public boolean renewLease(UUID jobId, UUID claimToken, Instant leaseUntil) {
    return repository.renewLease(jobId, claimToken, leaseUntil, ServerDeletionJobStatus.PROCESSING)
        == 1;
  }

  @Override
  @Transactional
  public boolean markCompleted(UUID jobId, UUID claimToken, Instant completedAt) {
    return repository.markCompleted(
            jobId,
            claimToken,
            completedAt,
            ServerDeletionJobStatus.PROCESSING,
            ServerDeletionJobStatus.COMPLETED)
        == 1;
  }
}
