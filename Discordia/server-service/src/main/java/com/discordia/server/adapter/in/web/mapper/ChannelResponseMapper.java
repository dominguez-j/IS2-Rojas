package com.discordia.server.adapter.in.web.mapper;

import com.discordia.server.adapter.in.web.dto.channel.ChannelResponse;
import com.discordia.server.adapter.in.web.dto.channel.ChannelWithPermissionsResponse;
import com.discordia.server.adapter.in.web.dto.channel.ServerChannelsResponse;
import com.discordia.server.application.result.category.ChannelWithPermissions;
import com.discordia.server.application.result.category.ServerChannelLayout;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.Permission;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Traduce el modelo de dominio de canales a los DTO de la API, incluidos los resultados agrupados
 * por categoría que devuelve la aplicación. Reutiliza {@link CategoryResponseMapper} para la
 * categoría de cada grupo.
 */
@Mapper(componentModel = "spring", uses = CategoryResponseMapper.class)
public interface ChannelResponseMapper {
  ChannelResponse toResponse(Channel domain);

  /** El canal viaja anidado y los permisos del viewer van como códigos, como en el detalle. */
  @Mapping(target = "myPermissions", source = "viewerPermissions")
  ChannelWithPermissionsResponse toResponse(ChannelWithPermissions domain);

  ServerChannelsResponse.CategoryGroupResponse toGroupResponse(
      ServerChannelLayout.CategoryGroup group);

  ServerChannelsResponse toGroupedResponse(ServerChannelLayout layout);

  /** Códigos de permisos ordenados por código, mismo criterio que {@code ServerResponseMapper}. */
  default List<String> toCodes(EffectivePermissions permissions) {
    return permissions.granted().stream().map(Permission::code).sorted().toList();
  }
}
