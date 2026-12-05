package com.discordia.server.adapter.in.web.dto.icon;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(
    name = "ServerIconsResponse",
    description = "Íconos de los servidores del usuario; los servidores sin ícono no aparecen.")
public record ServerIconsResponse(List<ServerIconResponse> icons) {}
