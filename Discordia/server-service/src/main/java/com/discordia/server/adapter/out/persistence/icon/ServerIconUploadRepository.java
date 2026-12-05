package com.discordia.server.adapter.out.persistence.icon;

import com.discordia.server.domain.model.ServerIconStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ServerIconUploadRepository extends JpaRepository<ServerIconUploadEntity, UUID> {

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select u from ServerIconUploadEntity u where u.uploadId = :uploadId")
  Optional<ServerIconUploadEntity> findByIdForUpdate(@Param("uploadId") UUID uploadId);

  Optional<ServerIconUploadEntity> findByUploadIdAndServerId(UUID uploadId, UUID serverId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "select u from ServerIconUploadEntity u where u.serverId = :serverId and u.selected = true")
  Optional<ServerIconUploadEntity> findSelectedForUpdate(@Param("serverId") UUID serverId);

  Optional<ServerIconUploadEntity> findByServerIdAndSelectedTrue(UUID serverId);

  List<ServerIconUploadEntity> findByServerIdInAndSelectedTrue(Collection<UUID> serverIds);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "select u from ServerIconUploadEntity u where u.serverId = :serverId and u.status = :status")
  List<ServerIconUploadEntity> findByServerIdAndStatusForUpdate(
      @Param("serverId") UUID serverId, @Param("status") ServerIconStatus status);

  List<ServerIconUploadEntity> findByServerIdOrderByCreatedAtAsc(UUID serverId);

  List<ServerIconUploadEntity> findByStatusAndUploadExpiresAtBeforeOrderByUploadExpiresAtAsc(
      ServerIconStatus status, Instant limit, Pageable page);
}
