package com.discordia.server.application.command.emoji;

import java.util.UUID;

public record DeleteServerEmojiCommand(UUID serverId, UUID emojiId, String requesterUsername) {}
