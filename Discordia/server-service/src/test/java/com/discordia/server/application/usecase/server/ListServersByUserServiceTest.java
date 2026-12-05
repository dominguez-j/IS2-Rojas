package com.discordia.server.application.usecase.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.server.ListServersByUserCommand;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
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
class ListServersByUserServiceTest {

  @Mock private ServerMemberRepositoryPort serverMemberRepositoryPort;

  @Mock private ServerRepositoryPort serverRepositoryPort;

  @InjectMocks private ListServersByUserService listServersByUserService;

  private static final String USERNAME = "username";
  private static final UUID SERVER_ID_1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID SERVER_ID_2 = UUID.fromString("00000000-0000-0000-0000-000000000002");

  @Test
  void shouldReturnServersWhereUserIsMember() {
    Instant joinedAt = Instant.now();
    List<ServerMember> memberships =
        List.of(
            new ServerMember(SERVER_ID_1, USERNAME, joinedAt),
            new ServerMember(SERVER_ID_2, USERNAME, joinedAt));

    Instant now = Instant.now();
    Server first =
        new Server(
            SERVER_ID_1, "Alpha", null, USERNAME, null, now, USERNAME, now, USERNAME, null, null);
    Server second =
        new Server(
            SERVER_ID_2, "Beta", null, USERNAME, null, now, USERNAME, now, USERNAME, null, null);

    when(serverMemberRepositoryPort.findByUsername(USERNAME)).thenReturn(memberships);
    when(serverRepositoryPort.findAllActiveByIdIn(List.of(SERVER_ID_1, SERVER_ID_2)))
        .thenReturn(List.of(first, second));

    List<Server> result = listServersByUserService.execute(new ListServersByUserCommand(USERNAME));

    assertThat(result).containsExactly(first, second);
  }

  @Test
  void shouldReturnEmptyListWhenUserHasNoMemberships() {
    when(serverMemberRepositoryPort.findByUsername(USERNAME)).thenReturn(List.of());

    List<Server> result = listServersByUserService.execute(new ListServersByUserCommand(USERNAME));

    assertThat(result).isEmpty();
  }
}
