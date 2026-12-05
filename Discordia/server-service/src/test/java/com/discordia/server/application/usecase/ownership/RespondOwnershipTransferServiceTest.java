package com.discordia.server.application.usecase.ownership;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.ownership.AcceptOwnershipTransferCommand;
import com.discordia.server.application.command.ownership.RejectOwnershipTransferCommand;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.OwnershipTransferRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.ownership.OwnershipTransferDetail;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.domain.exception.ownership.OwnershipTransferAccessDeniedException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferNotFoundException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferNotPendingException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferTargetNotMemberException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.OwnershipTransfer;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RespondOwnershipTransferServiceTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID TRANSFER_ID = UUID.fromString("00000000-0000-0000-0000-00000000000a");
  private static final Instant CREATED_AT = Instant.parse("2026-10-01T10:00:00Z");
  private static final Instant NOW = Instant.parse("2026-10-01T11:00:00Z");

  @Mock private ServerRepositoryPort servers;
  @Mock private ServerMemberRepositoryPort members;
  @Mock private OwnershipTransferRepositoryPort transfers;
  @Mock private ModerationAuditLoggerPort audit;

  private RespondOwnershipTransferService service;

  @BeforeEach
  void setUp() {
    service =
        new RespondOwnershipTransferService(
            servers,
            members,
            transfers,
            audit,
            mock(AuthorizationChangeNotifier.class),
            Clock.fixed(NOW, ZoneOffset.UTC));
    lenient()
        .when(transfers.findByIdForUpdate(TRANSFER_ID))
        .thenReturn(
            Optional.of(
                OwnershipTransfer.request(TRANSFER_ID, SERVER_ID, "owner", "juan", CREATED_AT)));
    lenient().when(servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    lenient().when(transfers.save(any())).thenAnswer(call -> call.getArgument(0));
  }

  private Server server() {
    return new Server(
        SERVER_ID,
        "Devs Club",
        null,
        "owner",
        null,
        CREATED_AT,
        "owner",
        CREATED_AT,
        "owner",
        null,
        null);
  }

  @Test
  void acceptingMakesRecipientTheNewOwner() {
    when(members.existsByServerIdAndUsername(SERVER_ID, "juan")).thenReturn(true);

    OwnershipTransferDetail detail =
        service.execute(new AcceptOwnershipTransferCommand(TRANSFER_ID, "juan"));

    ArgumentCaptor<Server> saved = ArgumentCaptor.forClass(Server.class);
    verify(servers).save(saved.capture());
    assertThat(saved.getValue().ownerUsername()).isEqualTo("juan");
    assertThat(saved.getValue().updatedAt()).isEqualTo(NOW);
    assertThat(detail.transfer().status()).isEqualTo(OwnershipTransfer.Status.ACCEPTED);
    assertThat(detail.transfer().respondedAt()).isEqualTo(NOW);
    assertThat(detail.serverName()).isEqualTo("Devs Club");
    // El dueño anterior no pierde la membresía.
    verify(members, never()).delete(any(), any());

    ArgumentCaptor<ModerationAuditEntry> auditCaptor =
        ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(auditCaptor.capture());
    ModerationAuditEntry entry = auditCaptor.getValue();
    assertThat(entry.action()).isEqualTo(ModerationAction.OWNERSHIP_TRANSFER_ACCEPTED);
    assertThat(entry.actor()).isEqualTo("juan");
    assertThat(entry.targetUsername()).isEqualTo("owner");
    assertThat(entry.createdAt()).isEqualTo(NOW);
  }

  @Test
  void rejectingKeepsTheOriginalOwner() {
    OwnershipTransferDetail detail =
        service.execute(new RejectOwnershipTransferCommand(TRANSFER_ID, "juan"));

    assertThat(detail.transfer().status()).isEqualTo(OwnershipTransfer.Status.REJECTED);
    verify(servers, never()).save(any());

    ArgumentCaptor<ModerationAuditEntry> auditCaptor =
        ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(auditCaptor.capture());
    ModerationAuditEntry entry = auditCaptor.getValue();
    assertThat(entry.action()).isEqualTo(ModerationAction.OWNERSHIP_TRANSFER_REJECTED);
    assertThat(entry.actor()).isEqualTo("juan");
    assertThat(entry.targetUsername()).isEqualTo("owner");
    assertThat(entry.createdAt()).isEqualTo(NOW);
  }

  @Test
  void failsWhenTransferDoesNotExist() {
    when(transfers.findByIdForUpdate(TRANSFER_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () -> service.execute(new AcceptOwnershipTransferCommand(TRANSFER_ID, "juan")))
        .isInstanceOf(OwnershipTransferNotFoundException.class);
  }

  @Test
  void onlyTheRecipientCanAccept() {
    assertThatThrownBy(
            () -> service.execute(new AcceptOwnershipTransferCommand(TRANSFER_ID, "owner")))
        .isInstanceOf(OwnershipTransferAccessDeniedException.class);
    verify(servers, never()).save(any());
    verify(transfers, never()).save(any());
  }

  @Test
  void cannotAcceptAnAlreadyRejectedTransfer() {
    when(transfers.findByIdForUpdate(TRANSFER_ID))
        .thenReturn(
            Optional.of(
                OwnershipTransfer.request(TRANSFER_ID, SERVER_ID, "owner", "juan", CREATED_AT)
                    .reject("juan", CREATED_AT)));

    assertThatThrownBy(
            () -> service.execute(new AcceptOwnershipTransferCommand(TRANSFER_ID, "juan")))
        .isInstanceOf(OwnershipTransferNotPendingException.class);
    verify(servers, never()).save(any());
  }

  @Test
  void cannotAcceptAfterLeavingTheServer() {
    when(members.existsByServerIdAndUsername(SERVER_ID, "juan")).thenReturn(false);

    assertThatThrownBy(
            () -> service.execute(new AcceptOwnershipTransferCommand(TRANSFER_ID, "juan")))
        .isInstanceOf(OwnershipTransferTargetNotMemberException.class);
    verify(servers, never()).save(any());
    verify(transfers, never()).save(any());
  }
}
