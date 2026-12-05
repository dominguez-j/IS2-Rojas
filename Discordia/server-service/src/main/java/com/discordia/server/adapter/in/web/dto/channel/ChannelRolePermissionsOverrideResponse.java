package com.discordia.server.adapter.in.web.dto.channel;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

@Schema(
    name = "ChannelRolePermissionsOverrideResponse",
    description = "Permisos de un rol en un canal específico.")
public record ChannelRolePermissionsOverrideResponse(
    @Schema(description = "Identificador del canal") UUID channelId,
    @Schema(description = "Identificador del rol") Long roleId,
    @Schema(
            description =
                "Códigos de los permisos vigentes del rol en este canal, en el orden del catálogo. "
                    + "Puede estar vacío.",
            example = "[\"view_channels\", \"send_messages\"]")
        List<String> permissions) {}
