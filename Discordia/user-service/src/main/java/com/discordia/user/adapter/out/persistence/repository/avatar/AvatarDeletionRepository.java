package com.discordia.user.adapter.out.persistence.repository.avatar;

import com.discordia.user.adapter.out.persistence.entity.avatar.AvatarDeletionEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface AvatarDeletionRepository extends JpaRepository<AvatarDeletionEntity, UUID> {
  List<AvatarDeletionEntity> findByUploadIdAndWithdrawnAtIsNullOrderByDeletionIdAsc(UUID uploadId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select d from AvatarDeletionEntity d where d.deletionId = :id")
  Optional<AvatarDeletionEntity> lockById(@Param("id") UUID id);

  @Query(
      "select d.deletionId from AvatarDeletionEntity d where d.completedAt is null and d.withdrawnAt is null and d.retryAfter <= :now and exists (select e.eventId from AvatarOutboxEntity e where e.eventId = d.eventId and e.publishedAt is not null) order by d.retryAfter, d.deletionId")
  List<UUID> findDue(@Param("now") Instant now, Pageable pageable);
}
