package com.discordia.server.adapter.in.web.mapper;

import com.discordia.server.adapter.in.web.dto.server.ServerDetailResponse;
import com.discordia.server.adapter.in.web.dto.server.ServerResponse;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import java.util.List;
import java.util.Set;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Traduce el modelo de dominio a los DTO de la API. Vive en el adaptador web porque conoce los
 * contratos HTTP; el mapper de persistencia no debe depender de ellos.
 */
@Mapper(componentModel = "spring")
public interface ServerResponseMapper {
  ServerResponse toResponse(Server domain);

  /**
   * El detalle agrega los permisos efectivos del viewer; van como argumento aparte, como en el
   * mapper de sobrescrituras de canal.
   */
  @Mapping(target = "myPermissions", source = "viewerPermissions")
  ServerDetailResponse toDetailResponse(Server domain, Set<Permission> viewerPermissions);

  /** Códigos de permisos ordenados como en {@code RoleResponse}, para viajar por la API. */
  default List<String> toCodes(Set<Permission> permissions) {
    return permissions.stream().map(Permission::code).sorted().toList();
  }
}
