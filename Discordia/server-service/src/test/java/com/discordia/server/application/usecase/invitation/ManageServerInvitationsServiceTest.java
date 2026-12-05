package com.discordia.server.application.usecase.invitation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.invitation.ListActiveServerInvitationsCommand;
import com.discordia.server.application.command.invitation.RevokeServerInvitationCommand;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerInvitationRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.exception.server.InvitationNotFoundException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerInvitation;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ManageServerInvitationsServiceTest {
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");
  private final ServerInvitationRepositoryPort invitations =
      mock(ServerInvitationRepositoryPort.class);
  private final ServerMemberRepositoryPort members = mock(ServerMemberRepositoryPort.class);
  private final ServerRepositoryPort servers = mock(ServerRepositoryPort.class);
  private final ModerationAuditLoggerPort audit = mock(ModerationAuditLoggerPort.class);
  private final UUID serverId = UUID.randomUUID();
  private final UUID invitationId = UUID.randomUUID();
  private ManageServerInvitationsService service;

  @BeforeEach
  void setUp() {
    service =
        new ManageServerInvitationsService(
            invitations, members, servers, Clock.fixed(NOW, ZoneOffset.UTC), audit);
    when(servers.findById(serverId)).thenReturn(Optional.of(activeServer()));
    when(members.existsByServerIdAndUsername(serverId, "mateo")).thenReturn(true);
  }

  @Test
  void listsOnlyInvitationsThatCanStillBeUsed() {
    ServerInvitation active = invitation(invitationId, NOW.plusSeconds(60), 2, 1, null);
    ServerInvitation expired = invitation(UUID.randomUUID(), NOW.minusSeconds(1), null, 0, null);
    ServerInvitation exhausted = invitation(UUID.randomUUID(), null, 1, 1, null);
    ServerInvitation revoked = invitation(UUID.randomUUID(), null, null, 0, NOW.minusSeconds(1));
    when(invitations.findAllByServerId(serverId))
        .thenReturn(List.of(active, expired, exhausted, revoked));

    assertThat(service.execute(new ListActiveServerInvitationsCommand(serverId, "mateo")))
        .containsExactly(active);
  }

  @Test
  void revokesInvitationImmediately() {
    ServerInvitation invitation = invitation(invitationId, null, null, 0, null);
    when(invitations.findByIdAndServerIdForUpdate(invitationId, serverId))
        .thenReturn(Optional.of(invitation));

    service.execute(new RevokeServerInvitationCommand(serverId, invitationId, "mateo"));

    verify(invitations).save(invitation.revokeAt(NOW));

    org.mockito.ArgumentCaptor<ModerationAuditEntry> auditCaptor =
        org.mockito.ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(auditCaptor.capture());
    ModerationAuditEntry entry = auditCaptor.getValue();
    assertThat(entry.serverId()).isEqualTo(serverId);
    assertThat(entry.actor()).isEqualTo("mateo");
    assertThat(entry.action()).isEqualTo(ModerationAction.INVITATION_REVOKED);
    assertThat(entry.createdAt()).isEqualTo(NOW);
  }

  @Test
  void rejectsNonMembersBeforeReadingInvitations() {
    when(members.existsByServerIdAndUsername(serverId, "intruso")).thenReturn(false);

    assertThatThrownBy(
            () -> service.execute(new ListActiveServerInvitationsCommand(serverId, "intruso")))
        .isInstanceOf(ServerAccessDeniedException.class);
    verify(invitations, never()).findAllByServerId(serverId);
  }

  @Test
  void reportsUnknownInvitation() {
    when(invitations.findByIdAndServerIdForUpdate(invitationId, serverId))
        .thenReturn(Optional.empty());

    assertThatThrownBy(
            () ->
                service.execute(new RevokeServerInvitationCommand(serverId, invitationId, "mateo")))
        .isInstanceOf(InvitationNotFoundException.class);
  }

  @Test
  void rejectsInvitationsOfADeletedServer() {
    when(servers.findById(serverId)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () -> service.execute(new ListActiveServerInvitationsCommand(serverId, "mateo")))
        .isInstanceOf(com.discordia.server.domain.exception.server.ServerNotFoundException.class);
    verify(invitations, never()).findAllByServerId(serverId);
  }

  private Server activeServer() {
    return new Server(
        serverId, "Servidor", null, "mateo", null, NOW, "mateo", NOW, "mateo", null, null);
  }

  private ServerInvitation invitation(
      UUID id, Instant expiresAt, Integer maxUses, int useCount, Instant revokedAt) {
    return new ServerInvitation(
        id,
        serverId,
        "hash-" + id,
        "mateo",
        NOW.minusSeconds(60),
        expiresAt,
        maxUses,
        useCount,
        revokedAt);
  }
}
