package com.discordia.server.application.usecase.ownership;

import com.discordia.server.application.command.ownership.RequestOwnershipTransferCommand;
import com.discordia.server.application.port.in.ownership.RequestOwnershipTransferUseCase;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.OwnershipTransferRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.ownership.OwnershipTransferDetail;
import com.discordia.server.domain.exception.ownership.OwnershipTransferAlreadyPendingException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferTargetNotMemberException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.OwnershipTransfer;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.Username;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Inicia una transferencia de propiedad. Solo crea la solicitud pendiente: el servidor sigue
 * teniendo el mismo propietario hasta que el destinatario la acepte.
 */
@Service
public class RequestOwnershipTransferService implements RequestOwnershipTransferUseCase {
  private final ServerRepositoryPort servers;
  private final ServerMemberRepositoryPort members;
  private final OwnershipTransferRepositoryPort transfers;
  private final ModerationAuditLoggerPort audit;
  private final Clock clock;

  public RequestOwnershipTransferService(
      ServerRepositoryPort servers,
      ServerMemberRepositoryPort members,
      OwnershipTransferRepositoryPort transfers,
      ModerationAuditLoggerPort audit,
      Clock clock) {
    this.servers = servers;
    this.members = members;
    this.transfers = transfers;
    this.audit = audit;
    this.clock = clock;
  }

  @Override
  @Transactional
  public OwnershipTransferDetail execute(RequestOwnershipTransferCommand command) {
    Server server =
        servers
            .findById(command.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + command.serverId()));

    String requester = new Username(command.requesterUsername()).value();
    if (!server.ownerUsername().equals(requester)) {
      throw new ServerAccessDeniedException("Only the server owner can transfer ownership");
    }

    OwnershipTransfer transfer =
        OwnershipTransfer.request(
            UUID.randomUUID(),
            server.serverId(),
            requester,
            command.targetUsername(),
            clock.instant());

    if (!members.existsByServerIdAndUsername(server.serverId(), transfer.toUsername())) {
      throw new OwnershipTransferTargetNotMemberException(
          "User " + transfer.toUsername() + " is not a member of server " + server.serverId());
    }
    if (transfers.findPendingByServerId(server.serverId()).isPresent()) {
      throw new OwnershipTransferAlreadyPendingException(
          "Server " + server.serverId() + " already has a pending ownership transfer");
    }

    OwnershipTransfer saved = transfers.save(transfer);

    // Audit log
    audit.log(
        ModerationAuditEntry.forOwnershipTransfer(
            server.serverId(),
            requester,
            ModerationAction.OWNERSHIP_TRANSFER_REQUESTED,
            transfer.toUsername(),
            clock.instant()));

    return new OwnershipTransferDetail(saved, server.name());
  }
}
