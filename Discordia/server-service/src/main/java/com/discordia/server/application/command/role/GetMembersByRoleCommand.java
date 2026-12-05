package com.discordia.server.application.command.role;

import java.util.UUID;
import org.springframework.lang.NonNull;

public record GetMembersByRoleCommand(@NonNull UUID serverId, @NonNull Long roleId) {}
