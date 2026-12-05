package com.discordia.bis.application.model.valueObject;

import java.time.Instant;
import java.util.UUID;

public record WorkerTask(
    UUID taskId,
    String taskKey,
    TaskKind kind,
    String payload,
    Instant scheduledAt,
    Instant nextAttemptAt,
    WorkerTaskState state,
    int technicalFailures,
    Instant lastFailureAt,
    UUID leaseToken,
    String leaseOwner,
    Instant leaseUntil,
    Instant createdAt) {}
