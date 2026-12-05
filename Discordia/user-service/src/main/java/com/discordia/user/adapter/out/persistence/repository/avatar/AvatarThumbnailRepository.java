package com.discordia.user.adapter.out.persistence.repository.avatar;

import com.discordia.user.adapter.out.persistence.entity.avatar.AvatarThumbnailEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AvatarThumbnailRepository extends JpaRepository<AvatarThumbnailEntity, UUID> {
  @Query(
      "select t.uploadId from AvatarThumbnailEntity t, AvatarUploadEntity a "
          + "where t.uploadId = a.uploadId and a.username = :username")
  List<UUID> findUploadIdsByOwner(@Param("username") String username);
}
