package com.discordia.server.application.command.invitation;

import java.util.UUID;

public record RevokeServerInvitationCommand(UUID serverId, UUID invitationId, String username) {}
