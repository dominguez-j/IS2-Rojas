package com.discordia.server.adapter.out.persistence.role;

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
public interface RoleRepository extends JpaRepository<RoleEntity, Long> {
  Optional<RoleEntity> findByRoleIdAndDeletedAtIsNull(Long roleId);

  List<RoleEntity> findByServerIdAndDeletedAtIsNullOrderByPositionAsc(UUID serverId);

  boolean existsByServerIdAndNameIgnoreCaseAndDeletedAtIsNull(UUID serverId, String name);

  @Query(
      "select coalesce(max(r.position), -1) from RoleEntity r "
          + "where r.serverId = :serverId and r.deletedAt is null")
  int findMaxPositionByServerId(@Param("serverId") UUID serverId);

  @Modifying
  @Query(
      "update MemberRoleEntity m set m.deletedAt = :now, m.deletedBy = :updatedBy, "
          + "m.updatedAt = :now, m.updatedBy = :updatedBy "
          + "where m.id.roleId = :roleId and m.deletedAt is null")
  int softDeleteAssignmentsByRoleId(
      @Param("roleId") Long roleId,
      @Param("updatedBy") String updatedBy,
      @Param("now") Instant now);
}
