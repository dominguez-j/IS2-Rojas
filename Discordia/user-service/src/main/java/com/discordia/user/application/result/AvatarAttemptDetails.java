package com.discordia.user.application.result;

import java.time.Instant;
import java.util.UUID;

public record AvatarAttemptDetails(
    UUID uploadId,
    String status,
    String reason,
    Instant requestedAt,
    Instant expiresAt,
    Instant confirmationDeadline) {}
