package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.ChannelRolePermission;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ChannelRolePermissionRepositoryPort {

  ChannelRolePermission save(ChannelRolePermission permission);

  /** Sobrescrituras vigentes de los roles indicados en un canal; las dadas de baja se ignoran. */
  List<ChannelRolePermission> findByChannelIdAndRoleIdIn(UUID channelId, Collection<Long> roleIds);

  /**
   * Incluye las sobrescrituras dadas de baja de un rol en un canal, que aún ocupan (channel_id,
   * role_id, permission_code), para poder reactivarlas en lugar de insertar filas que violarían la
   * clave primaria.
   */
  List<ChannelRolePermission> findAnyByChannelIdAndRoleId(UUID channelId, Long roleId);

  /**
   * Incluye las sobrescrituras dadas de baja de todos los roles del canal. Permite resolver en lote
   * y conservar la semántica de reemplazo: la mera existencia de una fila anula los permisos
   * globales del rol en ese canal.
   */
  List<ChannelRolePermission> findAnyByChannelId(UUID channelId);
}
