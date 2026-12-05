package com.discordia.server.application.usecase.ownership;

import com.discordia.server.application.command.ownership.ListReceivedOwnershipTransfersCommand;
import com.discordia.server.application.command.ownership.ListServerOwnershipTransfersCommand;
import com.discordia.server.application.port.in.ownership.ListReceivedOwnershipTransfersUseCase;
import com.discordia.server.application.port.in.ownership.ListServerOwnershipTransfersUseCase;
import com.discordia.server.application.port.out.OwnershipTransferRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.ownership.OwnershipTransferDetail;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.OwnershipTransfer;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.Username;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consultas de transferencias pendientes. Mientras no haya notificaciones en tiempo real, el
 * cliente pregunta por las recibidas al abrir la app y el propietario consulta la de su servidor.
 */
@Service
public class ListOwnershipTransfersService
    implements ListReceivedOwnershipTransfersUseCase, ListServerOwnershipTransfersUseCase {
  private final ServerRepositoryPort servers;
  private final OwnershipTransferRepositoryPort transfers;

  public ListOwnershipTransfersService(
      ServerRepositoryPort servers, OwnershipTransferRepositoryPort transfers) {
    this.servers = servers;
    this.transfers = transfers;
  }

  /** Omite las de servidores dados de baja: ya no hay nada que aceptar. */
  @Override
  @Transactional(readOnly = true)
  public List<OwnershipTransferDetail> execute(ListReceivedOwnershipTransfersCommand command) {
    List<OwnershipTransfer> pending =
        transfers.findPendingByToUsername(new Username(command.username()).value());
    if (pending.isEmpty()) {
      return List.of();
    }

    Map<UUID, Server> activeServers =
        servers
            .findAllActiveByIdIn(pending.stream().map(OwnershipTransfer::serverId).toList())
            .stream()
            .collect(Collectors.toMap(Server::serverId, Function.identity()));

    return pending.stream()
        .filter(transfer -> activeServers.containsKey(transfer.serverId()))
        .map(
            transfer ->
                new OwnershipTransferDetail(
                    transfer, activeServers.get(transfer.serverId()).name()))
        .toList();
  }

  @Override
  @Transactional(readOnly = true)
  public List<OwnershipTransferDetail> execute(ListServerOwnershipTransfersCommand command) {
    Server server =
        servers
            .findById(command.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + command.serverId()));

    if (!server.ownerUsername().equals(new Username(command.requesterUsername()).value())) {
      throw new ServerAccessDeniedException(
          "Only the server owner can see its ownership transfers");
    }

    return transfers.findPendingByServerId(server.serverId()).stream()
        .map(transfer -> new OwnershipTransferDetail(transfer, server.name()))
        .toList();
  }
}
