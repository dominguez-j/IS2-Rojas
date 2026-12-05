package com.discordia.server.adapter.out.persistence.ownership;

import com.discordia.server.domain.model.OwnershipTransfer;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface OwnershipTransferRepository extends JpaRepository<OwnershipTransferEntity, UUID> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select t from OwnershipTransferEntity t where t.transferId = :transferId")
  Optional<OwnershipTransferEntity> findByIdForUpdate(UUID transferId);

  Optional<OwnershipTransferEntity> findByServerIdAndStatus(
      UUID serverId, OwnershipTransfer.Status status);

  List<OwnershipTransferEntity> findAllByToUsernameAndStatusOrderByCreatedAtAsc(
      String toUsername, OwnershipTransfer.Status status);
}
