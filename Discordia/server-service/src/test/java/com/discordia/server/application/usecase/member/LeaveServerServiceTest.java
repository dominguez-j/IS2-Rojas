package com.discordia.server.application.usecase.member;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.member.LeaveServerCommand;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.domain.exception.member.MemberNotFoundException;
import com.discordia.server.domain.exception.member.OwnerCannotLeaveServerException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Server;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LeaveServerServiceTest {

  private ServerRepositoryPort servers;
  private ServerMemberRepositoryPort members;
  private LeaveServerService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000500");
  private static final String OWNER = "mateo";
  private static final String MEMBER = "lucia";

  @BeforeEach
  void setUp() {
    servers = mock(ServerRepositoryPort.class);
    members = mock(ServerMemberRepositoryPort.class);
    service = new LeaveServerService(servers, members, mock(AuthorizationChangeNotifier.class));
    when(servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));
  }

  @Test
  void shouldRemoveTheMembershipWhenAMemberLeaves() {
    when(members.existsByServerIdAndUsername(SERVER_ID, MEMBER)).thenReturn(true);

    service.execute(new LeaveServerCommand(SERVER_ID, MEMBER));

    verify(members).delete(SERVER_ID, MEMBER);
  }

  @Test
  void shouldNormalizeTheUsernameBeforeComparing() {
    when(members.existsByServerIdAndUsername(SERVER_ID, MEMBER)).thenReturn(true);

    service.execute(new LeaveServerCommand(SERVER_ID, " Lucia "));

    verify(members).delete(SERVER_ID, MEMBER);
  }

  @Test
  void shouldRejectTheOwner() {
    assertThatThrownBy(() -> service.execute(new LeaveServerCommand(SERVER_ID, OWNER)))
        .isInstanceOf(OwnerCannotLeaveServerException.class);

    verify(members, never()).delete(any(), any());
  }

  @Test
  void shouldFailWhenTheUserIsNotAMember() {
    when(members.existsByServerIdAndUsername(SERVER_ID, MEMBER)).thenReturn(false);

    assertThatThrownBy(() -> service.execute(new LeaveServerCommand(SERVER_ID, MEMBER)))
        .isInstanceOf(MemberNotFoundException.class);

    verify(members, never()).delete(any(), any());
  }

  @Test
  void shouldFailWhenTheServerDoesNotExist() {
    UUID missing = UUID.fromString("00000000-0000-0000-0000-000000000501");
    when(servers.findById(missing)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.execute(new LeaveServerCommand(missing, MEMBER)))
        .isInstanceOf(ServerNotFoundException.class);
  }

  private Server server() {
    Instant now = Instant.now();
    return new Server(SERVER_ID, "Dev", null, OWNER, null, now, OWNER, now, OWNER, null, null);
  }
}
