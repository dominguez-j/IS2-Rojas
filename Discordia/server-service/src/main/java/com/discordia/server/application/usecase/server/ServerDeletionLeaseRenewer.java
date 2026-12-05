package com.discordia.server.application.usecase.server;

import com.discordia.server.application.port.out.ServerDeletionJobPort;
import java.time.Clock;
import java.time.Instant;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class ServerDeletionLeaseRenewer {

  private final ServerDeletionJobPort jobs;
  private final ServerDeletionLeaseRegistry registry;
  private final Clock clock;
  private final long leaseDurationMs;

  public ServerDeletionLeaseRenewer(
      ServerDeletionJobPort jobs,
      ServerDeletionLeaseRegistry registry,
      Clock clock,
      @Value("${server-deletion.worker.lease-duration-ms:30000}") long leaseDurationMs) {
    this.jobs = jobs;
    this.registry = registry;
    this.clock = clock;
    this.leaseDurationMs = leaseDurationMs;
  }

  @Scheduled(fixedDelayString = "${server-deletion.worker.lease-renew-interval-ms:10000}")
  public void renewActiveLeases() {
    Instant leaseUntil = clock.instant().plusMillis(leaseDurationMs);
    for (ServerDeletionLeaseRegistry.Claim claim : registry.activeClaims()) {
      try {
        if (!jobs.renewLease(claim.jobId(), claim.claimToken(), leaseUntil)) {
          registry.unregister(claim.jobId());
        }
      } catch (RuntimeException exception) {
        log.warn("server_deletion_lease_renewal_failed jobId={}", claim.jobId(), exception);
      }
    }
  }
}
