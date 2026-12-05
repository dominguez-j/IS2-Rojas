package com.discordia.server.application.result.server;

import java.time.Instant;
import java.util.UUID;

public record ServerDeletionJob(
    UUID jobId,
    UUID serverId,
    String requestedBy,
    Instant requestedAt,
    UUID claimToken,
    int attempts) {}
