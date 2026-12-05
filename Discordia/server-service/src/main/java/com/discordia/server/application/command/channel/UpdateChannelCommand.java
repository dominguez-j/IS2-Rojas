package com.discordia.server.application.command.channel;

import java.util.UUID;

public record UpdateChannelCommand(UUID channelId, String name, String topic, Integer position) {}
