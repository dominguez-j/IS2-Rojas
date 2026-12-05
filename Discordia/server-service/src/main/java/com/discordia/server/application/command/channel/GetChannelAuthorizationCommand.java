package com.discordia.server.application.command.channel;

import java.util.UUID;

public record GetChannelAuthorizationCommand(UUID channelId, String username) {}
