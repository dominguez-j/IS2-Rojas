package com.discordia.server.adapter.out.persistence.channel;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ChannelRolePermissionRepository
    extends JpaRepository<ChannelRolePermissionEntity, ChannelRolePermissionId> {

  List<ChannelRolePermissionEntity> findByIdChannelIdAndIdRoleIdInAndDeletedAtIsNull(
      UUID channelId, Collection<Long> roleIds);

  /**
   * Incluye las sobrescrituras dadas de baja: la clave primaria sigue ocupada por ellas y el caso
   * de uso necesita revivir la fila en lugar de insertar una que violaría la PK.
   */
  List<ChannelRolePermissionEntity> findByIdChannelIdAndIdRoleId(UUID channelId, Long roleId);

  List<ChannelRolePermissionEntity> findByIdChannelId(UUID channelId);
}
