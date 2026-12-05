package com.discordia.server.application.command.channel;

import java.util.UUID;

public record GetChannelsByServerCommand(UUID serverId, String username) {}
