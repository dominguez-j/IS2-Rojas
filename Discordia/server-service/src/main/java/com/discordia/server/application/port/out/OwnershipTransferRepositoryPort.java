package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.OwnershipTransfer;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OwnershipTransferRepositoryPort {
  OwnershipTransfer save(OwnershipTransfer transfer);

  Optional<OwnershipTransfer> findByIdForUpdate(UUID transferId);

  Optional<OwnershipTransfer> findPendingByServerId(UUID serverId);

  List<OwnershipTransfer> findPendingByToUsername(String username);
}
