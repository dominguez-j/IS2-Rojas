package com.discordia.server.application.command.role;

import java.util.UUID;

public record RemoveRoleFromMemberCommand(UUID serverId, String memberUsername, Long roleId) {}
