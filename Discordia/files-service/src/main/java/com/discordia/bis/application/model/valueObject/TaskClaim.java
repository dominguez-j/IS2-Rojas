package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.application.exception.InvalidTaskClaim;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

/** Immutable receipt of a database claim; it does not fence external GCS requests. */
public record TaskClaim(
    UUID taskId,
    TaskKind kind,
    String payload,
    UUID token,
    Instant leaseUntil,
    Optional<RecoveryTaskTiming> recoveryTiming) {
  public TaskClaim(UUID taskId, TaskKind kind, String payload, UUID token, Instant leaseUntil) {
    this(taskId, kind, payload, token, leaseUntil, Optional.empty());
  }

  public TaskClaim {
    if (taskId == null
        || kind == null
        || payload == null
        || payload.isBlank()
        || token == null
        || leaseUntil == null
        || recoveryTiming == null) throw new InvalidTaskClaim();
    leaseUntil = leaseUntil.truncatedTo(ChronoUnit.MICROS);
  }
}
