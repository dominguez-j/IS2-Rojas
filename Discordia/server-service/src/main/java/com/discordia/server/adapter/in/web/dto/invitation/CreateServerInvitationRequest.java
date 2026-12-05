package com.discordia.server.adapter.in.web.dto.invitation;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

@Schema(
    name = "CreateServerInvitationRequest",
    description = "Opciones de una invitación nueva. Todos los campos son opcionales.")
public record CreateServerInvitationRequest(
    @Schema(
            description =
                "Segundos hasta que la invitación vence. Si se omite vence a los 7 días; 0 = no vence",
            example = "86400",
            minimum = "0",
            maximum = "604800")
        @Min(value = 0, message = "Max age cannot be negative")
        @Max(value = 604800, message = "Max age cannot exceed 7 days")
        Long maxAgeSeconds,
    @Schema(
            description = "Cantidad máxima de usos. Si se omite o es 0, los usos son ilimitados",
            example = "10",
            minimum = "0",
            maximum = "100")
        @Min(value = 0, message = "Max uses cannot be negative")
        @Max(value = 100, message = "Max uses cannot exceed 100")
        Integer maxUses) {}
