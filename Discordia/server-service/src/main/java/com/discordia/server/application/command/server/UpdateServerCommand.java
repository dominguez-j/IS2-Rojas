package com.discordia.server.application.command.server;

import java.util.UUID;

public record UpdateServerCommand(
    UUID serverId, String name, String description, Long defaultRoleId, String updatedBy) {}
