package com.discordia.server.application.usecase.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.member.ListServerMembersByRoleCommand;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.domain.exception.role.RoleNotFoundException;
import com.discordia.server.domain.exception.role.RoleServerMismatchException;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.ServerMember;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ListServerMembersByRoleServiceTest {

  private MemberRoleRepositoryPort memberRoleRepositoryPort;
  private RoleRepositoryPort roleRepositoryPort;
  private ServerMemberRepositoryPort serverMemberRepositoryPort;
  private ListServerMembersByRoleService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID OTHER_SERVER_ID =
      UUID.fromString("00000000-0000-0000-0000-000000000200");
  private static final String OWNER = "mateo";
  private static final Long ROLE_ID = 7L;

  @BeforeEach
  void setUp() {
    memberRoleRepositoryPort = org.mockito.Mockito.mock(MemberRoleRepositoryPort.class);
    roleRepositoryPort = org.mockito.Mockito.mock(RoleRepositoryPort.class);
    serverMemberRepositoryPort = org.mockito.Mockito.mock(ServerMemberRepositoryPort.class);
    service =
        new ListServerMembersByRoleService(
            memberRoleRepositoryPort, roleRepositoryPort, serverMemberRepositoryPort);
  }

  @Test
  void shouldReturnMembersWithTheRole() {
    stubRoleOf(SERVER_ID);
    when(memberRoleRepositoryPort.findByServerIdAndRoleId(SERVER_ID, ROLE_ID))
        .thenReturn(List.of(MemberRole.assign(SERVER_ID, "lucia", ROLE_ID, OWNER)));
    when(serverMemberRepositoryPort.findByServerIdAndUsername(SERVER_ID, "lucia"))
        .thenReturn(Optional.of(new ServerMember(SERVER_ID, "lucia", Instant.now())));

    List<ServerMember> result =
        service.execute(new ListServerMembersByRoleCommand(SERVER_ID, ROLE_ID));

    assertThat(result).hasSize(1);
    assertThat(result.get(0).username()).isEqualTo("lucia");
  }

  @Test
  void shouldSkipAssignmentsWhoseMemberIsGone() {
    stubRoleOf(SERVER_ID);
    when(memberRoleRepositoryPort.findByServerIdAndRoleId(SERVER_ID, ROLE_ID))
        .thenReturn(
            List.of(
                MemberRole.assign(SERVER_ID, "lucia", ROLE_ID, OWNER),
                MemberRole.assign(SERVER_ID, "ana", ROLE_ID, OWNER)));
    when(serverMemberRepositoryPort.findByServerIdAndUsername(SERVER_ID, "lucia"))
        .thenReturn(Optional.of(new ServerMember(SERVER_ID, "lucia", Instant.now())));
    when(serverMemberRepositoryPort.findByServerIdAndUsername(SERVER_ID, "ana"))
        .thenReturn(Optional.empty());

    List<ServerMember> result =
        service.execute(new ListServerMembersByRoleCommand(SERVER_ID, ROLE_ID));

    assertThat(result).hasSize(1);
    assertThat(result.get(0).username()).isEqualTo("lucia");
  }

  @Test
  void shouldReturnEmptyWhenNoMemberHasTheRole() {
    stubRoleOf(SERVER_ID);
    when(memberRoleRepositoryPort.findByServerIdAndRoleId(SERVER_ID, ROLE_ID))
        .thenReturn(List.of());

    assertThat(service.execute(new ListServerMembersByRoleCommand(SERVER_ID, ROLE_ID))).isEmpty();
  }

  @Test
  void shouldRejectRoleOfAnotherServer() {
    stubRoleOf(OTHER_SERVER_ID);

    assertThatThrownBy(
            () -> service.execute(new ListServerMembersByRoleCommand(SERVER_ID, ROLE_ID)))
        .isInstanceOf(RoleServerMismatchException.class);
  }

  @Test
  void shouldFailWhenRoleDoesNotExist() {
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () -> service.execute(new ListServerMembersByRoleCommand(SERVER_ID, ROLE_ID)))
        .isInstanceOf(RoleNotFoundException.class);
  }

  private void stubRoleOf(UUID serverId) {
    Instant now = Instant.now();
    Role role =
        new Role(ROLE_ID, serverId, "Moderador", "#5B6EF5", 0, now, OWNER, now, OWNER, null, null);
    when(roleRepositoryPort.findById(ROLE_ID)).thenReturn(Optional.of(role));
  }
}
