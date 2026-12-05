package com.discordia.user.application.command.confirmavatardeletion;

import java.time.Instant;
import java.util.UUID;

public record ConfirmAvatarDeletionCommand(
    UUID eventId, UUID deletionId, UUID uploadId, long requestNumber, Instant completedAt) {}
