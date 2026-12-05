package com.discordia.server.application.usecase.server;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.port.out.ServerDeletionJobPort;
import com.discordia.server.application.result.server.ServerDeletionJob;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class ServerDeletionWorkerTest {

  private static final Instant NOW = Instant.parse("2026-10-19T12:00:00Z");
  private static final Instant LEASE_UNTIL = NOW.plusMillis(30_000);
  private static final int BATCH_SIZE = 10;
  private static final long LEASE_DURATION_MS = 30_000;

  private ServerDeletionJobPort jobs;
  private ServerDeletionProcessor processor;
  private ServerDeletionLeaseRegistry leaseRegistry;
  private ServerDeletionWorker worker;

  @BeforeEach
  void setUp() {
    jobs = Mockito.mock(ServerDeletionJobPort.class);
    processor = Mockito.mock(ServerDeletionProcessor.class);
    leaseRegistry = Mockito.mock(ServerDeletionLeaseRegistry.class);
    worker =
        new ServerDeletionWorker(
            jobs,
            processor,
            leaseRegistry,
            Clock.fixed(NOW, ZoneOffset.UTC),
            BATCH_SIZE,
            LEASE_DURATION_MS);
  }

  @Test
  void claimsABatchAndProcessesEveryJob() {
    ServerDeletionJob first = job();
    ServerDeletionJob second = job();
    when(jobs.claimBatch(BATCH_SIZE, NOW, LEASE_UNTIL)).thenReturn(List.of(first, second));
    renews(first);
    renews(second);

    worker.processPending();

    verify(processor).process(first);
    verify(processor).process(second);
    verify(leaseRegistry).register(first.jobId(), first.claimToken());
    verify(leaseRegistry).register(second.jobId(), second.claimToken());
    verify(leaseRegistry).unregister(first.jobId());
    verify(leaseRegistry).unregister(second.jobId());
  }

  @Test
  void continuesWithTheRestOfTheBatchWhenOneJobFails() {
    ServerDeletionJob failing = job();
    ServerDeletionJob next = job();
    when(jobs.claimBatch(BATCH_SIZE, NOW, LEASE_UNTIL)).thenReturn(List.of(failing, next));
    renews(failing);
    renews(next);
    doThrow(new IllegalStateException("database down")).when(processor).process(failing);

    worker.processPending();

    verify(processor).process(next);
    verify(leaseRegistry).unregister(failing.jobId());
  }

  @Test
  void skipsJobsWhoseLeaseWasLost() {
    ServerDeletionJob job = job();
    when(jobs.claimBatch(BATCH_SIZE, NOW, LEASE_UNTIL)).thenReturn(List.of(job));
    when(jobs.renewLease(job.jobId(), job.claimToken(), LEASE_UNTIL)).thenReturn(false);

    worker.processPending();

    verify(processor, never()).process(job);
    verify(leaseRegistry).register(job.jobId(), job.claimToken());
    verify(leaseRegistry).unregister(job.jobId());
  }

  @Test
  void doesNothingWhenThereAreNoClaimableJobs() {
    when(jobs.claimBatch(BATCH_SIZE, NOW, LEASE_UNTIL)).thenReturn(List.of());

    worker.processPending();

    verify(processor, never()).process(any(ServerDeletionJob.class));
    verify(jobs, never()).renewLease(any(), any(), any());
  }

  private void renews(ServerDeletionJob job) {
    when(jobs.renewLease(job.jobId(), job.claimToken(), LEASE_UNTIL)).thenReturn(true);
  }

  private ServerDeletionJob job() {
    return new ServerDeletionJob(
        UUID.randomUUID(), UUID.randomUUID(), "mateo", NOW.minusSeconds(30), UUID.randomUUID(), 1);
  }
}
