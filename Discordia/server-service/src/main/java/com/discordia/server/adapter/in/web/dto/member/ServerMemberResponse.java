package com.discordia.server.adapter.in.web.dto.member;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Schema(name = "ServerMemberResponse", description = "Membresía de un usuario en un servidor.")
public record ServerMemberResponse(
    @Schema(description = "Id del servidor") UUID serverId,
    @Schema(description = "Username del usuario miembro") String username,
    @Schema(description = "Fecha en que se unió al servidor (RFC 3339 UTC)") Instant joinedAt,
    @Schema(description = "Roles asignados al miembro en el servidor") List<String> roles) {}
