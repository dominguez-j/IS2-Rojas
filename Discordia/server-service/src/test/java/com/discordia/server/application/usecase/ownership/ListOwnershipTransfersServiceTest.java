package com.discordia.server.application.usecase.ownership;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.ownership.ListReceivedOwnershipTransfersCommand;
import com.discordia.server.application.command.ownership.ListServerOwnershipTransfersCommand;
import com.discordia.server.application.port.out.OwnershipTransferRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.ownership.OwnershipTransferDetail;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.OwnershipTransfer;
import com.discordia.server.domain.model.Server;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ListOwnershipTransfersServiceTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID DELETED_SERVER_ID =
      UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final Instant NOW = Instant.parse("2026-10-01T10:00:00Z");

  @Mock private ServerRepositoryPort servers;
  @Mock private OwnershipTransferRepositoryPort transfers;

  @InjectMocks private ListOwnershipTransfersService service;

  private Server server() {
    return new Server(
        SERVER_ID, "Devs Club", null, "owner", null, NOW, "owner", NOW, "owner", null, null);
  }

  private OwnershipTransfer pendingTo(UUID serverId, String recipient) {
    return OwnershipTransfer.request(UUID.randomUUID(), serverId, "owner", recipient, NOW);
  }

  @Test
  void listsReceivedTransfersOfActiveServersWithTheirName() {
    OwnershipTransfer active = pendingTo(SERVER_ID, "juan");
    OwnershipTransfer ofDeletedServer = pendingTo(DELETED_SERVER_ID, "juan");
    when(transfers.findPendingByToUsername("juan")).thenReturn(List.of(active, ofDeletedServer));
    when(servers.findAllActiveByIdIn(List.of(SERVER_ID, DELETED_SERVER_ID)))
        .thenReturn(List.of(server()));

    List<OwnershipTransferDetail> result =
        service.execute(new ListReceivedOwnershipTransfersCommand("Juan"));

    assertThat(result).containsExactly(new OwnershipTransferDetail(active, "Devs Club"));
  }

  @Test
  void receivedListIsEmptyWithoutQueryingServersWhenNothingIsPending() {
    when(transfers.findPendingByToUsername("juan")).thenReturn(List.of());

    assertThat(service.execute(new ListReceivedOwnershipTransfersCommand("juan"))).isEmpty();
    verifyNoInteractions(servers);
  }

  @Test
  void ownerSeesThePendingTransferOfTheirServer() {
    OwnershipTransfer pending = pendingTo(SERVER_ID, "juan");
    when(servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(transfers.findPendingByServerId(SERVER_ID)).thenReturn(Optional.of(pending));

    List<OwnershipTransferDetail> result =
        service.execute(new ListServerOwnershipTransfersCommand(SERVER_ID, "owner"));

    assertThat(result).containsExactly(new OwnershipTransferDetail(pending, "Devs Club"));
  }

  @Test
  void onlyTheOwnerSeesTheServerTransfers() {
    when(servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));

    assertThatThrownBy(
            () -> service.execute(new ListServerOwnershipTransfersCommand(SERVER_ID, "juan")))
        .isInstanceOf(ServerAccessDeniedException.class);
  }
}
