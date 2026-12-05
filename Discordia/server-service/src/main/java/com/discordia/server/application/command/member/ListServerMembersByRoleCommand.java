package com.discordia.server.application.command.member;

import java.util.UUID;

public record ListServerMembersByRoleCommand(UUID serverId, Long roleId) {}
