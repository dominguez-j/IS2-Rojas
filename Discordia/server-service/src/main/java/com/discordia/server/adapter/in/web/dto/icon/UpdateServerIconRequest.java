package com.discordia.server.adapter.in.web.dto.icon;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

@Schema(
    name = "UpdateServerIconRequest",
    description = "Nuevo recorte del ícono vigente, identificado por su uploadId.")
public record UpdateServerIconRequest(
    @Schema(description = "Ícono que el cliente está viendo") @NotNull UUID uploadId,
    @NotNull @Valid ServerIconCropRequest crop) {}
