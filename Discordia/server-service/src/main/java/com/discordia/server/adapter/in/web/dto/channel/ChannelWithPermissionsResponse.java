package com.discordia.server.adapter.in.web.dto.channel;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(
    name = "ChannelWithPermissionsResponse",
    description = "Canal con los permisos efectivos del usuario autenticado sobre él.")
public record ChannelWithPermissionsResponse(
    @Schema(description = "Canal") ChannelResponse channel,
    @Schema(description = "Códigos de los permisos del usuario sobre el canal")
        List<String> myPermissions) {}
