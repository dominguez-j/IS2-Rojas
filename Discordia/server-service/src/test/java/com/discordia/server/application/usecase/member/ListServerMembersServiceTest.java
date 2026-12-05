package com.discordia.server.application.usecase.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.member.ListServerMembersCommand;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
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
class ListServerMembersServiceTest {

  @Mock private ServerMemberRepositoryPort serverMemberRepositoryPort;

  @InjectMocks private ListServerMembersService listServerMembersService;

  @Test
  void shouldReturnAllMembersOfServer() {
    UUID serverId = UUID.fromString("00000000-0000-0000-0000-000000000001");
    String user1 = "user1";
    String user2 = "user2";
    Instant joinedAt = Instant.now();
    ServerMember first = new ServerMember(serverId, user1, joinedAt);
    ServerMember second = new ServerMember(serverId, user2, joinedAt);

    when(serverMemberRepositoryPort.findByServerId(serverId)).thenReturn(List.of(first, second));

    List<ServerMember> result =
        listServerMembersService.execute(new ListServerMembersCommand(serverId));

    assertThat(result).containsExactly(first, second);
  }
}
