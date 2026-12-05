package com.discordia.server.application.usecase.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.member.ListMutedMembersCommand;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerMute;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ListMutedMembersServiceTest {

  private ServerRepositoryPort servers;
  private ServerMuteRepositoryPort mutes;
  private ListMutedMembersService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000500");
  private static final String OWNER = "mateo";
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @BeforeEach
  void setUp() {
    servers = mock(ServerRepositoryPort.class);
    mutes = mock(ServerMuteRepositoryPort.class);
    service =
        new ListMutedMembersService(
            mutes,
            new ServerPermissionVerifier(
                mock(ServerMemberRepositoryPort.class),
                mock(MemberRoleRepositoryPort.class),
                mock(RolePermissionRepositoryPort.class),
                mutes,
                servers,
                Clock.systemUTC()),
            Clock.fixed(NOW, ZoneOffset.UTC));
    when(servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));
  }

  @Test
  void shouldListTheActiveMutes() {
    ServerMute mute = ServerMute.of(SERVER_ID, "lucia", OWNER, NOW, NOW.plusSeconds(600));
    when(mutes.findActiveByServerId(SERVER_ID, NOW)).thenReturn(List.of(mute));

    List<ServerMute> result = service.execute(new ListMutedMembersCommand(SERVER_ID), OWNER);

    assertThat(result).containsExactly(mute);
  }

  private Server server() {
    return new Server(SERVER_ID, "server", null, OWNER, null, NOW, OWNER, NOW, OWNER, null, null);
  }
}
