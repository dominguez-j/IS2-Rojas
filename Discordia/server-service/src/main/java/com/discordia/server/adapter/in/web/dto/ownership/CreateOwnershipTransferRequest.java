package com.discordia.server.adapter.in.web.dto.ownership;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

@Schema(
    name = "CreateOwnershipTransferRequest",
    description = "Miembro del servidor que recibiría la propiedad.")
public record CreateOwnershipTransferRequest(
    @Schema(description = "Username del miembro destinatario", example = "juan")
        @NotBlank(message = "Target username is required")
        String targetUsername) {}
