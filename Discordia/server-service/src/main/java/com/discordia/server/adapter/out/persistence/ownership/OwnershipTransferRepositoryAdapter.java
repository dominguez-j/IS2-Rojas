package com.discordia.server.adapter.out.persistence.ownership;

import com.discordia.server.application.port.out.OwnershipTransferRepositoryPort;
import com.discordia.server.domain.model.OwnershipTransfer;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class OwnershipTransferRepositoryAdapter implements OwnershipTransferRepositoryPort {
  private final OwnershipTransferRepository repository;

  @Override
  public OwnershipTransfer save(OwnershipTransfer transfer) {
    return toDomain(repository.save(toEntity(transfer)));
  }

  @Override
  public Optional<OwnershipTransfer> findByIdForUpdate(UUID transferId) {
    return repository.findByIdForUpdate(transferId).map(this::toDomain);
  }

  @Override
  public Optional<OwnershipTransfer> findPendingByServerId(UUID serverId) {
    return repository
        .findByServerIdAndStatus(serverId, OwnershipTransfer.Status.PENDING)
        .map(this::toDomain);
  }

  @Override
  public List<OwnershipTransfer> findPendingByToUsername(String username) {
    return repository
        .findAllByToUsernameAndStatusOrderByCreatedAtAsc(username, OwnershipTransfer.Status.PENDING)
        .stream()
        .map(this::toDomain)
        .toList();
  }

  private OwnershipTransferEntity toEntity(OwnershipTransfer transfer) {
    return new OwnershipTransferEntity(
        transfer.transferId(),
        transfer.serverId(),
        transfer.fromUsername(),
        transfer.toUsername(),
        transfer.status(),
        transfer.createdAt(),
        transfer.respondedAt());
  }

  private OwnershipTransfer toDomain(OwnershipTransferEntity entity) {
    return new OwnershipTransfer(
        entity.getTransferId(),
        entity.getServerId(),
        entity.getFromUsername(),
        entity.getToUsername(),
        entity.getStatus(),
        entity.getCreatedAt(),
        entity.getRespondedAt());
  }
}
