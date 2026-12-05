package com.discordia.server.adapter.in.web.mapper;

import com.discordia.server.adapter.in.web.dto.channel.ChannelRolePermissionsOverrideResponse;
import com.discordia.server.application.result.channel.ChannelRolePermissionsOverride;
import com.discordia.server.domain.model.Permission;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.mapstruct.Mapper;

/** Traduce el modelo de dominio de sobrescrituras de permisos a los DTO de la API. */
@Mapper(componentModel = "spring")
public interface ChannelRolePermissionsOverrideResponseMapper {

  default ChannelRolePermissionsOverrideResponse toResponse(
      ChannelRolePermissionsOverride domain, UUID channelId, Long roleId) {
    return new ChannelRolePermissionsOverrideResponse(
        channelId, roleId, toCodes(domain.permissions()));
  }

  /** Códigos en el orden del catálogo (el orden del enum), no en el del set. */
  default List<String> toCodes(Set<Permission> permissions) {
    return permissions.stream().sorted().map(Permission::code).toList();
  }
}
