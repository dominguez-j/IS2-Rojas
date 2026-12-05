package com.discordia.server.adapter.out.persistence.role;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface MemberRoleRepository extends JpaRepository<MemberRoleEntity, MemberRoleId> {
  Optional<MemberRoleEntity> findByIdServerIdAndIdMemberUsernameAndIdRoleIdAndDeletedAtIsNull(
      UUID serverId, String memberUsername, Long roleId);

  List<MemberRoleEntity> findByIdServerIdAndIdRoleIdAndDeletedAtIsNullOrderByIdMemberUsernameAsc(
      UUID serverId, Long roleId);

  List<MemberRoleEntity> findByIdServerIdAndIdMemberUsernameAndDeletedAtIsNull(
      UUID serverId, String memberUsername);

  List<MemberRoleEntity> findByIdServerIdAndDeletedAtIsNull(UUID serverId);

  /**
   * Incluye las asignaciones dadas de baja: la clave primaria sigue ocupada por ellas y el caso de
   * uso necesita revivir la fila en lugar de insertar una que violaría la PK.
   */
  Optional<MemberRoleEntity> findByIdServerIdAndIdMemberUsernameAndIdRoleId(
      UUID serverId, String memberUsername, Long roleId);

  /**
   * Borra físicamente todas las asignaciones de un miembro. Hace falta antes de eliminar la
   * membresía: members_roles tiene FK a server_members, así que no pueden quedar filas de un rol
   * apuntando a un miembro que ya no existe.
   */
  @Modifying
  @Query(
      "delete from MemberRoleEntity m "
          + "where m.id.serverId = :serverId and m.id.memberUsername = :memberUsername")
  int deleteAllByServerIdAndMemberUsername(
      @Param("serverId") UUID serverId, @Param("memberUsername") String memberUsername);
}
