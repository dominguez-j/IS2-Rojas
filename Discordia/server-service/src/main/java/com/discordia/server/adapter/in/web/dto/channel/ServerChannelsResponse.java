package com.discordia.server.adapter.in.web.dto.channel;

import com.discordia.server.adapter.in.web.dto.category.CategoryResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(
    name = "ServerChannelsResponse",
    description =
        "Canales de un servidor agrupados por categoría, con la sección general separada. "
            + "Cada canal lleva los permisos del usuario autenticado sobre él.")
public record ServerChannelsResponse(
    @Schema(description = "Categorías ordenadas con sus canales")
        List<CategoryGroupResponse> categories,
    @Schema(description = "Canales sin categoría (sección general), ordenados")
        List<ChannelWithPermissionsResponse> uncategorized) {

  @Schema(name = "CategoryGroupResponse", description = "Categoría con sus canales ordenados.")
  public record CategoryGroupResponse(
      @Schema(description = "Categoría") CategoryResponse category,
      @Schema(description = "Canales de la categoría con los permisos del usuario")
          List<ChannelWithPermissionsResponse> channels) {}
}
