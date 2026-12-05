package com.discordia.server.adapter.in.web.dto.invitation;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(
    name = "ActiveServerInvitationResponse",
    description = "Invitación activa administrable. Nunca incluye el token ni su hash.")
public record ActiveServerInvitationResponse(
    @Schema(description = "Identificador de la invitación") UUID invitationId,
    @Schema(description = "Id del servidor al que invita") UUID serverId,
    @Schema(description = "Username de quien creó la invitación") String createdBy,
    @Schema(description = "Fecha de creación (RFC 3339 UTC)") Instant createdAt,
    @Schema(
            description = "Fecha de vencimiento (RFC 3339 UTC); null si no vence",
            types = {"string", "null"})
        Instant expiresAt,
    @Schema(
            description = "Cantidad máxima de usos; null si es ilimitada",
            types = {"integer", "null"})
        Integer maxUses,
    @Schema(description = "Cantidad de usos consumidos") int useCount) {}
