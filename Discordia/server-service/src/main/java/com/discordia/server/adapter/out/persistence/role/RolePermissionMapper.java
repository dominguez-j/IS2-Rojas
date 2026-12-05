package com.discordia.server.adapter.out.persistence.role;

import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.RolePermission;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

/**
 * Traduce entre el modelo de dominio y la entidad JPA de permisos asignados a un rol. El permiso se
 * persiste como su código (`view_channels`, etc.) y el enum se reconstruye con {@link
 * Permission#fromCode(String)}.
 */
@Mapper(componentModel = "spring")
public interface RolePermissionMapper {

  @Mapping(target = "id.roleId", source = "roleId")
  @Mapping(target = "id.permissionCode", source = "permission", qualifiedByName = "permissionCode")
  PermissionRoleEntity toEntity(RolePermission domain);

  @Mapping(target = "roleId", source = "id.roleId")
  @Mapping(target = "permission", source = "id.permissionCode", qualifiedByName = "permission")
  RolePermission toDomain(PermissionRoleEntity entity);

  @Named("permissionCode")
  default String permissionCode(Permission permission) {
    return permission.code();
  }

  @Named("permission")
  default Permission permission(String code) {
    return Permission.fromCode(code);
  }
}
