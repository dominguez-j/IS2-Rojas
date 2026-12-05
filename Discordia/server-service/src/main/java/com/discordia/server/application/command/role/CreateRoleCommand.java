package com.discordia.server.application.command.role;

import com.discordia.server.domain.model.Permission;
import java.util.Set;
import java.util.UUID;

public record CreateRoleCommand(
    UUID serverId, String name, String color, Set<Permission> permissions) {

  public CreateRoleCommand {
    permissions = permissions == null ? Set.of() : Set.copyOf(permissions);
  }
}
