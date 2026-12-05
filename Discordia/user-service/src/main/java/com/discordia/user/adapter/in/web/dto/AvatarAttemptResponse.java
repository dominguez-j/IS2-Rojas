package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

public record AvatarAttemptResponse(
    UUID uploadId,
    String status,
    @Schema(types = {"string", "null"}) String reason,
    Instant requestedAt,
    Instant expiresAt,
    Instant confirmationDeadline) {}
