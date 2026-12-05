package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.MemberRole;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MemberRoleRepositoryPort {
  MemberRole save(MemberRole memberRole);

  /** Solo la asignación vigente; una dada de baja se trata como ausente. */
  Optional<MemberRole> findByServerIdAndUsernameAndRoleId(
      UUID serverId, String username, Long roleId);

  /**
   * Incluye la asignación dada de baja que aún ocupa la clave primaria, para poder reactivarla en
   * lugar de insertar una fila que la violaría.
   */
  Optional<MemberRole> findAnyByServerIdAndUsernameAndRoleId(
      UUID serverId, String username, Long roleId);

  List<MemberRole> findByServerIdAndRoleId(UUID serverId, Long roleId);

  /** Asignaciones vigentes de todo el servidor, para resolver permisos en lote. */
  List<MemberRole> findByServerIdAndDeletedAtIsNull(UUID serverId);

  List<MemberRole> findByServerIdAndMemberUsernameAndDeletedAtIsNull(
      UUID serverId, String memberUsername);
}
