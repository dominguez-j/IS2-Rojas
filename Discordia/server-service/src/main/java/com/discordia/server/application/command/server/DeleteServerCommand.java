package com.discordia.server.application.command.server;

import java.util.UUID;

public record DeleteServerCommand(UUID serverId, String deletedBy) {}
