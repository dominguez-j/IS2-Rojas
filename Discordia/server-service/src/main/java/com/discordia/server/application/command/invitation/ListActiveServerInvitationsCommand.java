package com.discordia.server.application.command.invitation;

import java.util.UUID;

public record ListActiveServerInvitationsCommand(UUID serverId, String username) {}
