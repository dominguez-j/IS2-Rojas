package com.discordia.server.application.command.channel;

import java.util.UUID;

public record DeleteChannelCommand(UUID channelId, String requesterUsername) {}
