package com.discordia.server.adapter.in.web.dto.ownership;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(
    name = "OwnershipTransferResponse",
    description = "Solicitud de transferencia de propiedad de un servidor.")
public record OwnershipTransferResponse(
    @Schema(description = "Identificador de la transferencia") UUID transferId,
    @Schema(description = "Id del servidor que se transfiere") UUID serverId,
    @Schema(description = "Nombre del servidor", example = "Comunidad Dev") String serverName,
    @Schema(description = "Username del propietario que inició la transferencia")
        String fromUsername,
    @Schema(description = "Username del miembro destinatario") String toUsername,
    @Schema(
            description = "Estado de la transferencia",
            allowableValues = {"PENDING", "ACCEPTED", "REJECTED"})
        String status,
    @Schema(description = "Fecha de la solicitud (RFC 3339 UTC)") Instant createdAt,
    @Schema(
            description = "Fecha de la respuesta (RFC 3339 UTC); null mientras está pendiente",
            types = {"string", "null"})
        Instant respondedAt) {}
