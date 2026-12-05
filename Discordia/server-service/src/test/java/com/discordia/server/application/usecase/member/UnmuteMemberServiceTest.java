package com.discordia.server.application.usecase.member;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.member.UnmuteMemberCommand;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.member.MuteNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class UnmuteMemberServiceTest {

  private ServerRepositoryPort servers;
  private ServerMuteRepositoryPort mutes;
  private ModerationAuditLoggerPort audit;
  private UnmuteMemberService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000500");
  private static final String OWNER = "mateo";
  private static final String TARGET = "lucia";
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @BeforeEach
  void setUp() {
    servers = mock(ServerRepositoryPort.class);
    mutes = mock(ServerMuteRepositoryPort.class);
    audit = mock(ModerationAuditLoggerPort.class);
    ServerMemberRepositoryPort members = mock(ServerMemberRepositoryPort.class);
    service =
        new UnmuteMemberService(
            servers,
            mutes,
            new ServerPermissionVerifier(
                members,
                mock(MemberRoleRepositoryPort.class),
                mock(RolePermissionRepositoryPort.class),
                mutes,
                servers,
                Clock.systemUTC()),
            audit,
            mock(AuthorizationChangeNotifier.class),
            Clock.fixed(NOW, ZoneOffset.UTC));
    when(servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));
  }

  @Test
  void shouldDeleteTheMute() {
    when(mutes.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(true);

    service.execute(new UnmuteMemberCommand(SERVER_ID, TARGET), OWNER);

    verify(mutes).delete(SERVER_ID, TARGET);
    verify(audit)
        .log(ModerationAuditEntry.of(SERVER_ID, OWNER, ModerationAction.UNMUTE, TARGET, NOW));
  }

  @Test
  void shouldRejectWhenTheMemberIsNotMuted() {
    when(mutes.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(false);

    assertThatThrownBy(() -> service.execute(new UnmuteMemberCommand(SERVER_ID, TARGET), OWNER))
        .isInstanceOf(MuteNotFoundException.class)
        .hasMessage("User " + TARGET + " is not muted in server " + SERVER_ID);
  }

  private Server server() {
    return new Server(SERVER_ID, "server", null, OWNER, null, NOW, OWNER, NOW, OWNER, null, null);
  }
}
