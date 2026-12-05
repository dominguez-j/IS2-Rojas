package com.discordia.server.application.usecase.ownership;

import com.discordia.server.application.command.ownership.AcceptOwnershipTransferCommand;
import com.discordia.server.application.command.ownership.RejectOwnershipTransferCommand;
import com.discordia.server.application.event.AuthorizationChangeReason;
import com.discordia.server.application.port.in.ownership.AcceptOwnershipTransferUseCase;
import com.discordia.server.application.port.in.ownership.RejectOwnershipTransferUseCase;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.OwnershipTransferRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.ownership.OwnershipTransferDetail;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.domain.exception.ownership.OwnershipTransferNotFoundException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferTargetNotMemberException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.OwnershipTransfer;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resuelve una transferencia pendiente. La fila se bloquea al leerla para que dos respuestas
 * simultáneas no puedan aceptar y rechazar la misma solicitud.
 */
@Service
public class RespondOwnershipTransferService
    implements AcceptOwnershipTransferUseCase, RejectOwnershipTransferUseCase {
  private final ServerRepositoryPort servers;
  private final ServerMemberRepositoryPort members;
  private final OwnershipTransferRepositoryPort transfers;
  private final ModerationAuditLoggerPort audit;
  private final AuthorizationChangeNotifier notifier;
  private final Clock clock;

  public RespondOwnershipTransferService(
      ServerRepositoryPort servers,
      ServerMemberRepositoryPort members,
      OwnershipTransferRepositoryPort transfers,
      ModerationAuditLoggerPort audit,
      AuthorizationChangeNotifier notifier,
      Clock clock) {
    this.servers = servers;
    this.members = members;
    this.transfers = transfers;
    this.audit = audit;
    this.notifier = notifier;
    this.clock = clock;
  }

  @Override
  @Transactional
  public OwnershipTransferDetail execute(AcceptOwnershipTransferCommand command) {
    Instant now = clock.instant();
    OwnershipTransfer transfer = findTransfer(command.transferId());
    Server server = findServer(transfer.serverId());
    OwnershipTransfer accepted = transfer.accept(command.username(), now);

    // El destinatario pudo abandonar el servidor mientras la solicitud estaba pendiente.
    if (!members.existsByServerIdAndUsername(server.serverId(), accepted.toUsername())) {
      throw new OwnershipTransferTargetNotMemberException(
          "User "
              + accepted.toUsername()
              + " is no longer a member of server "
              + server.serverId());
    }

    servers.save(server.transferOwnershipTo(accepted.toUsername(), now));
    OwnershipTransfer savedAccepted = transfers.save(accepted);

    // Audit log para aceptación
    audit.log(
        ModerationAuditEntry.forOwnershipTransfer(
            server.serverId(),
            command.username(),
            ModerationAction.OWNERSHIP_TRANSFER_ACCEPTED,
            accepted.fromUsername(),
            now));

    notifier.serverChanged(server.serverId(), AuthorizationChangeReason.OWNERSHIP_TRANSFERRED);
    return new OwnershipTransferDetail(savedAccepted, server.name());
  }

  @Override
  @Transactional
  public OwnershipTransferDetail execute(RejectOwnershipTransferCommand command) {
    OwnershipTransfer transfer = findTransfer(command.transferId());
    Server server = findServer(transfer.serverId());
    OwnershipTransfer rejected = transfer.reject(command.username(), clock.instant());
    OwnershipTransfer savedRejected = transfers.save(rejected);

    // Audit log para rechazo
    audit.log(
        ModerationAuditEntry.forOwnershipTransfer(
            server.serverId(),
            command.username(),
            ModerationAction.OWNERSHIP_TRANSFER_REJECTED,
            transfer.fromUsername(),
            clock.instant()));

    return new OwnershipTransferDetail(savedRejected, server.name());
  }

  private OwnershipTransfer findTransfer(UUID transferId) {
    return transfers
        .findByIdForUpdate(transferId)
        .orElseThrow(
            () ->
                new OwnershipTransferNotFoundException(
                    "Ownership transfer not found with id " + transferId));
  }

  private Server findServer(UUID serverId) {
    return servers
        .findById(serverId)
        .orElseThrow(() -> new ServerNotFoundException("Server not found with id " + serverId));
  }
}
