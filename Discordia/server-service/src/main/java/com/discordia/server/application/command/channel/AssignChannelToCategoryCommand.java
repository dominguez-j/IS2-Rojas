package com.discordia.server.application.command.channel;

import java.util.UUID;

public record AssignChannelToCategoryCommand(UUID channelId, UUID categoryId, Integer position) {}
