package com.discordia.server.application.command.icon;

import java.util.UUID;

public record ConfirmServerIconFileDeletionCommand(
    UUID deletionId, UUID uploadId, long requestNo) {}
