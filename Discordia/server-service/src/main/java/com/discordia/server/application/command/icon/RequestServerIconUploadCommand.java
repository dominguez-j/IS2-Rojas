package com.discordia.server.application.command.icon;

import com.discordia.server.domain.model.IconCrop;
import java.util.UUID;

public record RequestServerIconUploadCommand(
    UUID serverId, String contentType, long sizeBytes, IconCrop crop, String requesterUsername) {}
