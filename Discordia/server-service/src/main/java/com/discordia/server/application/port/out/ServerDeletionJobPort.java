package com.discordia.server.application.port.out;

import com.discordia.server.application.result.server.ServerDeletionJob;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ServerDeletionJobPort {

  void enqueue(UUID serverId, String requestedBy, Instant requestedAt);

  List<ServerDeletionJob> claimBatch(int batchSize, Instant now, Instant leaseUntil);

  boolean renewLease(UUID jobId, UUID claimToken, Instant leaseUntil);

  boolean markCompleted(UUID jobId, UUID claimToken, Instant completedAt);
}
