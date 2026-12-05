package com.discordia.server.adapter.in.web.dto.member;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(name = "ServerMuteResponse", description = "Silencio vigente de un usuario en un servidor.")
public record ServerMuteResponse(
    @Schema(description = "Id del servidor") UUID serverId,
    @Schema(description = "Username del usuario silenciado") String username,
    @Schema(description = "Username de quien aplicó el silencio") String mutedBy,
    @Schema(description = "Fecha en que se aplicó el silencio (RFC 3339 UTC)") Instant mutedAt,
    @Schema(description = "Fecha en que vence el silencio (RFC 3339 UTC)") Instant mutedUntil) {}
