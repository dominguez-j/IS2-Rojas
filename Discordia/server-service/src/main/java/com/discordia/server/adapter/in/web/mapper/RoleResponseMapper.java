package com.discordia.server.adapter.in.web.mapper;

import com.discordia.server.adapter.in.web.dto.role.MemberRoleResponse;
import com.discordia.server.adapter.in.web.dto.role.RoleResponse;
import com.discordia.server.application.result.role.RoleWithPermissions;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Role;
import java.util.List;
import java.util.Set;
import org.mapstruct.Mapper;

/** Traduce el modelo de dominio de roles a los DTO de la API. */
@Mapper(componentModel = "spring")
public interface RoleResponseMapper {
  RoleResponse toResponse(Role domain);

  MemberRoleResponse toResponse(MemberRole domain);

  /** Agrega los permisos vigentes del rol a la respuesta. */
  default RoleResponse toResponse(RoleWithPermissions domain) {
    RoleResponse role = toResponse(domain.role());
    return new RoleResponse(
        role.roleId(),
        role.serverId(),
        role.name(),
        role.color(),
        role.position(),
        role.createdAt(),
        toCodes(domain.permissions()));
  }

  /** Códigos en el orden del catálogo (el orden del enum), no en el del set. */
  default List<String> toCodes(Set<Permission> permissions) {
    return permissions.stream().sorted().map(Permission::code).toList();
  }
}
