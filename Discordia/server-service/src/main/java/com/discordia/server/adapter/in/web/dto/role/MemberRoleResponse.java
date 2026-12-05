package com.discordia.server.adapter.in.web.dto.role;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

@Schema(name = "MemberRoleResponse", description = "Asignación de un rol de servidor a un miembro.")
public record MemberRoleResponse(
    @Schema(description = "Identificador del servidor") UUID serverId,
    @Schema(description = "Username del miembro asignado") String memberUsername,
    @Schema(description = "Identificador del rol asignado") Long roleId,
    @Schema(description = "Fecha de asignación (RFC 3339 UTC)") String assignedAt) {}
