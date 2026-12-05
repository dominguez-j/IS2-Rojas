package com.discordia.server.application.command.emoji;

import java.util.UUID;

public record GetServerEmojisCommand(UUID serverId, String requesterUsername) {}
