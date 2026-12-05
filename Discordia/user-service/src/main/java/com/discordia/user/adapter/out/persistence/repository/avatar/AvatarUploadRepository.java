package com.discordia.user.adapter.out.persistence.repository.avatar;

import com.discordia.user.adapter.out.persistence.entity.avatar.AvatarUploadEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AvatarUploadRepository extends JpaRepository<AvatarUploadEntity, UUID> {
  @Query("select a.username from AvatarUploadEntity a where a.uploadId = :uploadId")
  Optional<String> findOwner(@Param("uploadId") UUID uploadId);

  @Query(
      "select coalesce(max(a.requestSequence), 0) from AvatarUploadEntity a where a.username = :username")
  long lastSequence(@Param("username") String username);

  Optional<AvatarUploadEntity> findByUsernameAndStatus(String username, String status);

  List<AvatarUploadEntity> findAllByUsernameAndStatus(String username, String status);

  @Query(
      "select a from AvatarUploadEntity a where a.username = :owner and a.validationOutcome is null and a.cancelledAt is null")
  List<AvatarUploadEntity> findUnresolvedByOwner(@Param("owner") String owner);

  @Query(
      "select a.uploadId from AvatarUploadEntity a where a.validationOutcome is null and (a.confirmationDeadline <= :now or a.cancelledAt is not null) "
          + "and not exists (select d.deletionId from AvatarDeletionEntity d where d.uploadId = a.uploadId) order by a.confirmationDeadline, a.uploadId")
  List<UUID> findUnconfirmedDue(@Param("now") Instant now, Pageable page);
}
