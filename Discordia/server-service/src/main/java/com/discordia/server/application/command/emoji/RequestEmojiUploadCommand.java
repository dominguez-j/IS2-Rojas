package com.discordia.server.application.command.emoji;

import java.util.UUID;

public record RequestEmojiUploadCommand(
    UUID serverId, String name, String contentType, long sizeBytes, String requesterUsername) {}
