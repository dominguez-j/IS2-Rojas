package com.discordia.server.application.usecase.invitation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.invitation.GenerateServerInvitationCommand;
import com.discordia.server.application.port.out.InvitationTokenGenerator;
import com.discordia.server.application.port.out.InvitationTokenHasher;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerInvitationRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerInvitation;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class GenerateServerInvitationServiceTest {
  private final ServerRepositoryPort servers = mock(ServerRepositoryPort.class);
  private final ServerMemberRepositoryPort members = mock(ServerMemberRepositoryPort.class);
  private final ServerInvitationRepositoryPort invitations =
      mock(ServerInvitationRepositoryPort.class);
  private final InvitationTokenGenerator generator = mock(InvitationTokenGenerator.class);
  private final InvitationTokenHasher hasher = mock(InvitationTokenHasher.class);
  private final ModerationAuditLoggerPort audit = mock(ModerationAuditLoggerPort.class);
  private final UUID serverId = UUID.randomUUID();
  private final Instant now = Instant.parse("2026-10-05T12:00:00Z");
  private GenerateServerInvitationService service;

  @BeforeEach
  void setUp() {
    service =
        new GenerateServerInvitationService(
            servers,
            members,
            invitations,
            generator,
            hasher,
            Clock.fixed(now, ZoneOffset.UTC),
            audit);
    when(servers.findById(serverId)).thenReturn(Optional.of(server("owner")));
    when(generator.generate()).thenReturn("token");
    when(hasher.hash("token")).thenReturn("hash");
    when(invitations.save(any())).thenAnswer(call -> call.getArgument(0));
  }

  @Test
  void ownerGetsPlainTokenWhileOnlyItsHashIsStored() {
    var generated = service.execute(command("owner", 3600L, 10));

    assertThat(generated.token()).isEqualTo("token");
    ServerInvitation saved = savedInvitation();
    assertThat(saved.tokenHash()).isEqualTo("hash");
    assertThat(saved.serverId()).isEqualTo(serverId);
    assertThat(saved.createdBy()).isEqualTo("owner");
    assertThat(saved.createdAt()).isEqualTo(now);
    assertThat(saved.expiresAt()).isEqualTo(now.plusSeconds(3600));
    assertThat(saved.maxUses()).isEqualTo(10);
    assertThat(saved.useCount()).isZero();
    assertThat(generated.invitation()).isEqualTo(saved);

    ArgumentCaptor<ModerationAuditEntry> auditCaptor =
        ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(auditCaptor.capture());
    ModerationAuditEntry entry = auditCaptor.getValue();
    assertThat(entry.serverId()).isEqualTo(serverId);
    assertThat(entry.actor()).isEqualTo("owner");
    assertThat(entry.action()).isEqualTo(ModerationAction.INVITATION_GENERATED);
    assertThat(entry.createdAt()).isEqualTo(now);
  }

  @Test
  void memberCanCreateInvitation() {
    when(members.existsByServerIdAndUsername(serverId, "mateo")).thenReturn(true);

    var generated = service.execute(command("mateo", null, null));

    assertThat(generated.invitation().createdBy()).isEqualTo("mateo");
  }

  @Test
  void omittedLimitsExpireInSevenDaysWithUnlimitedUses() {
    service.execute(command("owner", null, null));

    ServerInvitation saved = savedInvitation();
    assertThat(saved.expiresAt())
        .isEqualTo(now.plus(GenerateServerInvitationService.DEFAULT_MAX_AGE));
    assertThat(saved.maxUses()).isNull();
  }

  @Test
  void zeroLimitsMeanNeverExpiresAndUnlimitedUses() {
    service.execute(command("owner", 0L, 0));

    ServerInvitation saved = savedInvitation();
    assertThat(saved.expiresAt()).isNull();
    assertThat(saved.maxUses()).isNull();
  }

  @Test
  void nonMemberCannotCreateInvitation() {
    when(members.existsByServerIdAndUsername(serverId, "intruso")).thenReturn(false);

    assertThatThrownBy(() -> service.execute(command("intruso", null, null)))
        .isInstanceOf(ServerAccessDeniedException.class);
    verify(invitations, never()).save(any());
  }

  @Test
  void missingServerIsReported() {
    UUID unknown = UUID.randomUUID();
    when(servers.findById(unknown)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () ->
                service.execute(new GenerateServerInvitationCommand(unknown, "owner", null, null)))
        .isInstanceOf(ServerNotFoundException.class);
    verify(invitations, never()).save(any());
  }

  private GenerateServerInvitationCommand command(
      String username, Long maxAgeSeconds, Integer maxUses) {
    return new GenerateServerInvitationCommand(serverId, username, maxAgeSeconds, maxUses);
  }

  private ServerInvitation savedInvitation() {
    ArgumentCaptor<ServerInvitation> captor = ArgumentCaptor.forClass(ServerInvitation.class);
    verify(invitations).save(captor.capture());
    return captor.getValue();
  }

  private Server server(String owner) {
    return new Server(serverId, "Comunidad", null, owner, null, now, owner, now, owner, null, null);
  }
}
