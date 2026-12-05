package com.discordia.server.application.usecase.server;

import com.discordia.server.application.port.out.ServerDeletionJobPort;
import com.discordia.server.application.result.server.ServerDeletionJob;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class ServerDeletionWorker {

  private final ServerDeletionJobPort jobs;
  private final ServerDeletionProcessor processor;
  private final ServerDeletionLeaseRegistry leaseRegistry;
  private final Clock clock;
  private final int batchSize;
  private final long leaseDurationMs;

  public ServerDeletionWorker(
      ServerDeletionJobPort jobs,
      ServerDeletionProcessor processor,
      ServerDeletionLeaseRegistry leaseRegistry,
      Clock clock,
      @Value("${server-deletion.worker.batch-size:10}") int batchSize,
      @Value("${server-deletion.worker.lease-duration-ms:30000}") long leaseDurationMs) {
    this.jobs = jobs;
    this.processor = processor;
    this.leaseRegistry = leaseRegistry;
    this.clock = clock;
    this.batchSize = batchSize;
    this.leaseDurationMs = leaseDurationMs;
  }

  public void processPending() {
    Instant now = clock.instant();
    List<ServerDeletionJob> claimed =
        jobs.claimBatch(batchSize, now, now.plusMillis(leaseDurationMs));

    claimed.forEach(job -> leaseRegistry.register(job.jobId(), job.claimToken()));
    try {
      for (ServerDeletionJob job : claimed) {
        process(job);
      }
    } finally {
      claimed.forEach(job -> leaseRegistry.unregister(job.jobId()));
    }
  }

  private void process(ServerDeletionJob job) {
    if (!jobs.renewLease(
        job.jobId(), job.claimToken(), clock.instant().plusMillis(leaseDurationMs))) {
      log.warn("server_deletion_lease_lost jobId={} serverId={}", job.jobId(), job.serverId());
      return;
    }

    try {
      processor.process(job);
    } catch (RuntimeException exception) {
      log.warn(
          "server_deletion_cleanup_failed jobId={} serverId={}",
          job.jobId(),
          job.serverId(),
          exception);
    }
  }
}
