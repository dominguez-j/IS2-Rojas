package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.AttachmentClosureResult;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Stores the cleanup workflow and fences concurrent broker consumers. */
public interface AttachmentCleanupExecutionRepository {
  /** Exact bucket and generation; zero means install the fence without a known generation. */
  record Generation(String bucket, long number) {}

  /** No generation means request closure. */
  record Work(
      UUID uploadId,
      UUID token,
      Instant eligibleAt,
      Optional<Generation> generation,
      int failures) {}

  /**
   * @param uploadId durable identity
   * @return eligible work reserved in the caller's transaction, or empty for a stale signal
   */
  Optional<Work> claimExecution(UUID uploadId);

  /**
   * @param uploadId identity from a delivery that could not claim work
   * @return remaining lease or eligibility delay for pending work, or empty if there is none
   */
  Optional<Duration> executionDelay(UUID uploadId);

  /**
   * @param uploadId durable identity locked by the caller
   * @param result authenticated Messaging result
   * @return whether the decision advanced the workflow
   */
  boolean acceptClosure(UUID uploadId, AttachmentClosureResult result);

  /**
   * @param uploadId locked reservation identity
   * @param generation verified generation, or zero to fence a reservation without a known version
   * @return whether this generation was newly admitted for a closed reservation
   */
  boolean enqueueGeneration(UUID uploadId, Generation generation);

  /**
   * Preserves a live version before a fenced write can hide it.
   *
   * @param work claimed work for the same bucket
   * @param generation observed version of the reserved key
   * @param allowNew whether the reservation itself establishes provenance
   * @return whether the current lease owns the claim and the version is durably admitted
   */
  boolean preserveObservedGeneration(Work work, long generation, boolean allowNew);

  /**
   * @param work claimed work
   * @return whether the persisted next generation should be dispatched now
   */
  boolean complete(Work work);

  /**
   * @param work claimed work
   * @return whether another dispatch is needed, or empty for a stale token
   */
  Optional<Boolean> fail(Work work);
}
