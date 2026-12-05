package com.discordia.server.application.usecase.ownership;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.ownership.RequestOwnershipTransferCommand;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.OwnershipTransferRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.ownership.OwnershipTransferDetail;
import com.discordia.server.domain.exception.ownership.InvalidOwnershipTransferTargetException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferAlreadyPendingException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferTargetNotMemberException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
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
class RequestOwnershipTransferServiceTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final Instant NOW = Instant.parse("2026-10-01T10:00:00Z");

  @Mock private ServerRepositoryPort servers;
  @Mock private ServerMemberRepositoryPort members;
  @Mock private OwnershipTransferRepositoryPort transfers;
  @Mock private ModerationAuditLoggerPort audit;

  private RequestOwnershipTransferService service;

  @BeforeEach
  void setUp() {
    service =
        new RequestOwnershipTransferService(
            servers, members, transfers, audit, Clock.fixed(NOW, ZoneOffset.UTC));
    lenient().when(servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));
  }

  private Server server() {
    return new Server(
        SERVER_ID, "Devs Club", null, "owner", null, NOW, "owner", NOW, "owner", null, null);
  }

  private RequestOwnershipTransferCommand command(String requester, String target) {
    return new RequestOwnershipTransferCommand(SERVER_ID, requester, target);
  }

  @Test
  void ownerCreatesPendingTransferToMember() {
    when(members.existsByServerIdAndUsername(SERVER_ID, "juan")).thenReturn(true);
    when(transfers.findPendingByServerId(SERVER_ID)).thenReturn(Optional.empty());
    when(transfers.save(any())).thenAnswer(call -> call.getArgument(0));

    OwnershipTransferDetail detail = service.execute(command("owner", "Juan"));

    assertThat(detail.serverName()).isEqualTo("Devs Club");
    OwnershipTransfer transfer = detail.transfer();
    assertThat(transfer.transferId()).isNotNull();
    assertThat(transfer.serverId()).isEqualTo(SERVER_ID);
    assertThat(transfer.fromUsername()).isEqualTo("owner");
    assertThat(transfer.toUsername()).isEqualTo("juan");
    assertThat(transfer.status()).isEqualTo(OwnershipTransfer.Status.PENDING);
    assertThat(transfer.createdAt()).isEqualTo(NOW);
    verify(servers, never()).save(any());

    ArgumentCaptor<ModerationAuditEntry> auditCaptor =
        ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(auditCaptor.capture());
    ModerationAuditEntry entry = auditCaptor.getValue();
    assertThat(entry.serverId()).isEqualTo(SERVER_ID);
    assertThat(entry.actor()).isEqualTo("owner");
    assertThat(entry.action()).isEqualTo(ModerationAction.OWNERSHIP_TRANSFER_REQUESTED);
    assertThat(entry.targetUsername()).isEqualTo("juan");
    assertThat(entry.createdAt()).isEqualTo(NOW);
  }

  @Test
  void failsWhenServerDoesNotExist() {
    when(servers.findById(SERVER_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.execute(command("owner", "juan")))
        .isInstanceOf(ServerNotFoundException.class);
    verify(transfers, never()).save(any());
  }

  @Test
  void onlyTheOwnerCanTransfer() {
    assertThatThrownBy(() -> service.execute(command("juan", "pedro")))
        .isInstanceOf(ServerAccessDeniedException.class);
    verify(transfers, never()).save(any());
  }

  @Test
  void ownerCannotTransferToThemselves() {
    assertThatThrownBy(() -> service.execute(command("owner", "owner")))
        .isInstanceOf(InvalidOwnershipTransferTargetException.class);
    verify(transfers, never()).save(any());
  }

  @Test
  void cannotTransferToNonMember() {
    when(members.existsByServerIdAndUsername(SERVER_ID, "extrano")).thenReturn(false);

    assertThatThrownBy(() -> service.execute(command("owner", "extrano")))
        .isInstanceOf(OwnershipTransferTargetNotMemberException.class);
    verify(transfers, never()).save(any());
  }

  @Test
  void cannotStartSecondTransferWhileOneIsPending() {
    when(members.existsByServerIdAndUsername(SERVER_ID, "juan")).thenReturn(true);
    when(transfers.findPendingByServerId(SERVER_ID))
        .thenReturn(
            Optional.of(
                OwnershipTransfer.request(UUID.randomUUID(), SERVER_ID, "owner", "pedro", NOW)));

    assertThatThrownBy(() -> service.execute(command("owner", "juan")))
        .isInstanceOf(OwnershipTransferAlreadyPendingException.class);
    verify(transfers, never()).save(any());
  }
}
