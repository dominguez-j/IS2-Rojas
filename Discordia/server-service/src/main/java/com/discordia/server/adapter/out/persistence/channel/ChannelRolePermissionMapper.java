package com.discordia.server.adapter.out.persistence.channel;

import com.discordia.server.domain.model.ChannelRolePermission;
import com.discordia.server.domain.model.Permission;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

/**
 * Traduce entre el modelo de dominio y la entidad JPA de permisos sobrescritos de un rol en un
 * canal. El permiso se persiste como su código (`view_channels`, etc.) y el enum se reconstruye con
 * {@link Permission#fromCode(String)}.
 */
@Mapper(componentModel = "spring")
public interface ChannelRolePermissionMapper {

  @Mapping(target = "id.channelId", source = "channelId")
  @Mapping(target = "id.roleId", source = "roleId")
  @Mapping(target = "id.permissionCode", source = "permission", qualifiedByName = "permissionCode")
  ChannelRolePermissionEntity toEntity(ChannelRolePermission domain);

  @Mapping(target = "channelId", source = "id.channelId")
  @Mapping(target = "roleId", source = "id.roleId")
  @Mapping(target = "permission", source = "id.permissionCode", qualifiedByName = "permission")
  ChannelRolePermission toDomain(ChannelRolePermissionEntity entity);

  @Named("permissionCode")
  default String permissionCode(Permission permission) {
    return permission.code();
  }

  @Named("permission")
  default Permission permission(String code) {
    return Permission.fromCode(code);
  }
}
