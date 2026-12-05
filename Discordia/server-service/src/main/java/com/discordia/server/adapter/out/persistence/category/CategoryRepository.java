package com.discordia.server.adapter.out.persistence.category;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface CategoryRepository extends JpaRepository<CategoryEntity, UUID> {
  Optional<CategoryEntity> findByCategoryIdAndDeletedAtIsNull(UUID categoryId);

  List<CategoryEntity> findByServerIdAndDeletedAtIsNullOrderByPositionAsc(UUID serverId);

  boolean existsByServerIdAndNameIgnoreCaseAndDeletedAtIsNull(UUID serverId, String name);

  @Query(
      "select coalesce(max(c.position), -1) from CategoryEntity c "
          + "where c.serverId = :serverId and c.deletedAt is null")
  int findMaxPositionByServerId(@Param("serverId") UUID serverId);

  @Modifying
  @Query(
      "update CategoryEntity c set c.deletedAt = :now, c.deletedBy = :updatedBy, "
          + "c.updatedAt = :now, c.updatedBy = :updatedBy "
          + "where c.serverId = :serverId and c.deletedAt is null")
  int softDeleteByServerId(
      @Param("serverId") UUID serverId,
      @Param("updatedBy") String updatedBy,
      @Param("now") Instant now);

  @Modifying
  @Query("delete from CategoryEntity c where c.categoryId = :categoryId")
  int hardDeleteById(@Param("categoryId") UUID categoryId);
}
