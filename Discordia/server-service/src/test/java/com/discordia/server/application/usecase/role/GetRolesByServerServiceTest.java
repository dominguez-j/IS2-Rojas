package com.discordia.server.application.usecase.role;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.role.GetRolesByServerCommand;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.role.RoleWithPermissions;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.RolePermission;
import com.discordia.server.domain.model.Server;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GetRolesByServerServiceTest {

  private RoleRepositoryPort roleRepositoryPort;
  private RolePermissionRepositoryPort rolePermissionRepositoryPort;
  private ServerRepositoryPort serverRepositoryPort;
  private GetRolesByServerService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final String OWNER = "mateo";

  @BeforeEach
  void setUp() {
    roleRepositoryPort = org.mockito.Mockito.mock(RoleRepositoryPort.class);
    rolePermissionRepositoryPort = org.mockito.Mockito.mock(RolePermissionRepositoryPort.class);
    serverRepositoryPort = org.mockito.Mockito.mock(ServerRepositoryPort.class);
    service =
        new GetRolesByServerService(
            roleRepositoryPort, rolePermissionRepositoryPort, serverRepositoryPort);
  }

  @Test
  void shouldReturnEachRoleWithItsVigentPermissions() {
    Role moderator = role(1L, "Moderador", 1);
    Role helper = role(2L, "Ayudante", 2);
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(roleRepositoryPort.findByServerId(SERVER_ID)).thenReturn(List.of(moderator, helper));
    when(rolePermissionRepositoryPort.findByRoleIdIn(List.of(1L, 2L)))
        .thenReturn(
            List.of(
                RolePermission.grant(1L, Permission.VIEW_CHANNELS, OWNER),
                RolePermission.grant(1L, Permission.BAN_MEMBERS, OWNER)));

    List<RoleWithPermissions> result = service.execute(new GetRolesByServerCommand(SERVER_ID));

    assertThat(result).hasSize(2);
    assertThat(result.get(0).permissions())
        .containsExactly(Permission.VIEW_CHANNELS, Permission.BAN_MEMBERS);
    assertThat(result.get(1).permissions()).isEmpty();
  }

  @Test
  void shouldReturnAnEmptyListWhenTheServerHasNoRoles() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(roleRepositoryPort.findByServerId(SERVER_ID)).thenReturn(List.of());

    List<RoleWithPermissions> result = service.execute(new GetRolesByServerCommand(SERVER_ID));

    assertThat(result).isEmpty();
  }

  @Test
  void shouldFailWhenServerDoesNotExist() {
    UUID missingId = UUID.fromString("00000000-0000-0000-0000-000000000999");
    when(serverRepositoryPort.findById(missingId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.execute(new GetRolesByServerCommand(missingId)))
        .isInstanceOf(ServerNotFoundException.class);
  }

  private Role role(Long id, String name, int position) {
    Instant now = Instant.now();
    return new Role(id, SERVER_ID, name, "#5B6EF5", position, now, OWNER, now, OWNER, null, null);
  }

  private Server server() {
    Instant now = Instant.now();
    return new Server(SERVER_ID, "server", null, OWNER, null, now, OWNER, now, OWNER, null, null);
  }
}
