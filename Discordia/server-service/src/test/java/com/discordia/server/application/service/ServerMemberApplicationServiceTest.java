package com.discordia.server.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.member.KickMemberCommand;
import com.discordia.server.application.command.member.LeaveServerCommand;
import com.discordia.server.application.command.member.ListServerMembersByRoleCommand;
import com.discordia.server.application.command.member.ListServerMembersCommand;
import com.discordia.server.application.command.server.GetServerCommand;
import com.discordia.server.application.port.in.member.KickMemberUseCase;
import com.discordia.server.application.port.in.member.LeaveServerUseCase;
import com.discordia.server.application.port.in.member.ListServerMembersByRoleUseCase;
import com.discordia.server.application.port.in.member.ListServerMembersUseCase;
import com.discordia.server.application.port.in.server.GetServerUseCase;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerMember;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ServerMemberApplicationServiceTest {

  @Mock private GetServerUseCase getServerUseCase;

  @Mock private ListServerMembersUseCase listServerMembersUseCase;

  @Mock private ListServerMembersByRoleUseCase listServerMembersByRoleUseCase;

  @Mock private KickMemberUseCase kickMemberUseCase;

  @Mock private LeaveServerUseCase leaveServerUseCase;

  @InjectMocks private ServerMemberApplicationService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String USERNAME = "username";
  private static final Long ROLE_ID = 7L;

  @Test
  void shouldListMembersWhenServerExists() {
    Instant now = Instant.now();
    Server server =
        new Server(
            SERVER_ID, "Dev", null, USERNAME, null, now, USERNAME, now, USERNAME, null, null);
    ServerMember member = new ServerMember(SERVER_ID, USERNAME, now);

    when(getServerUseCase.execute(any(GetServerCommand.class))).thenReturn(server);
    when(listServerMembersUseCase.execute(any(ListServerMembersCommand.class)))
        .thenReturn(List.of(member));

    List<ServerMember> result = service.listMembers(SERVER_ID, null);

    assertThat(result).containsExactly(member);
    verify(getServerUseCase).execute(any(GetServerCommand.class));
    verify(listServerMembersUseCase).execute(any(ListServerMembersCommand.class));
  }

  @Test
  void shouldDelegateToRoleFilterWhenRoleIdIsGiven() {
    Instant now = Instant.now();
    Server server =
        new Server(
            SERVER_ID, "Dev", null, USERNAME, null, now, USERNAME, now, USERNAME, null, null);
    ServerMember member = new ServerMember(SERVER_ID, USERNAME, now);

    when(getServerUseCase.execute(any(GetServerCommand.class))).thenReturn(server);
    when(listServerMembersByRoleUseCase.execute(any(ListServerMembersByRoleCommand.class)))
        .thenReturn(List.of(member));

    List<ServerMember> result = service.listMembers(SERVER_ID, ROLE_ID);

    assertThat(result).containsExactly(member);
    verify(listServerMembersByRoleUseCase)
        .execute(new ListServerMembersByRoleCommand(SERVER_ID, ROLE_ID));
  }

  @Test
  void shouldThrowNotFoundWhenServerDoesNotExist() {
    when(getServerUseCase.execute(any(GetServerCommand.class)))
        .thenThrow(new ServerNotFoundException("Server not found with id " + SERVER_ID));

    assertThatThrownBy(() -> service.listMembers(SERVER_ID, null))
        .isInstanceOf(ServerNotFoundException.class);
  }

  @Test
  void shouldDelegateKickMemberToUseCase() {
    service.kickMember(SERVER_ID, "target-username", USERNAME);

    verify(kickMemberUseCase)
        .execute(new KickMemberCommand(SERVER_ID, "target-username"), USERNAME);
  }

  @Test
  void shouldDelegateLeaveServerToUseCase() {
    service.leaveServer(SERVER_ID, USERNAME);

    verify(leaveServerUseCase).execute(new LeaveServerCommand(SERVER_ID, USERNAME));
  }
}
