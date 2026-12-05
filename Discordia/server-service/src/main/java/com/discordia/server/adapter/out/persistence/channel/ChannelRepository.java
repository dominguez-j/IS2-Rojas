package com.discordia.server.adapter.out.persistence.channel;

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
public interface ChannelRepository extends JpaRepository<ChannelEntity, UUID> {
  List<ChannelEntity> findByServerIdAndDeletedAtIsNull(UUID serverId);

  List<ChannelEntity> findByServerIdAndCategoryIdAndDeletedAtIsNullOrderByPositionAsc(
      UUID serverId, UUID categoryId);

  List<ChannelEntity> findByServerIdAndCategoryIdIsNullAndDeletedAtIsNullOrderByPositionAsc(
      UUID serverId);

  Optional<ChannelEntity> findByChannelIdAndDeletedAtIsNull(UUID channelId);

  boolean existsByNameAndServerIdAndCategoryIdAndDeletedAtIsNull(
      String name, UUID serverId, UUID categoryId);

  boolean existsByNameAndServerIdAndCategoryIdIsNullAndDeletedAtIsNull(String name, UUID serverId);

  @Query(
      "select coalesce(max(c.position), -1) from ChannelEntity c "
          + "where c.serverId = :serverId and c.categoryId = :categoryId and c.deletedAt is null")
  int findMaxPositionByServerIdAndCategoryId(
      @Param("serverId") UUID serverId, @Param("categoryId") UUID categoryId);

  @Query(
      "select coalesce(max(c.position), -1) from ChannelEntity c "
          + "where c.serverId = :serverId and c.categoryId is null and c.deletedAt is null")
  int findMaxPositionByServerIdAndCategoryIdIsNull(@Param("serverId") UUID serverId);

  @Modifying
  @Query(
      "update ChannelEntity c set c.categoryId = null, c.updatedAt = :updatedAt, "
          + "c.updatedBy = :updatedBy where c.categoryId = :categoryId and c.deletedAt is null")
  int unassignCategory(
      @Param("categoryId") UUID categoryId,
      @Param("updatedBy") String updatedBy,
      @Param("updatedAt") Instant updatedAt);

  @Modifying
  @Query("delete from ChannelEntity c where c.channelId = :channelId")
  int hardDeleteById(@Param("channelId") UUID channelId);

  @Modifying
  @Query(
      "update ChannelEntity c set c.deletedAt = :now, c.deletedBy = :updatedBy, "
          + "c.updatedAt = :now, c.updatedBy = :updatedBy "
          + "where c.serverId = :serverId and c.deletedAt is null")
  int softDeleteByServerId(
      @Param("serverId") UUID serverId,
      @Param("updatedBy") String updatedBy,
      @Param("now") Instant now);
}
