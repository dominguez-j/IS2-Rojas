package com.discordia.server.adapter.in.web.dto.icon;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

@Schema(
    name = "ServerIconCropRequest",
    description =
        "Recorte circular, igual que el de la foto de perfil: dimensiones declaradas del archivo;"
            + " centros y radio en escala entera 0..10000. El radio es relativo a la mitad del"
            + " lado menor; centros omitidos valen 5000 y un radio omitido, el mayor que entra.")
public record ServerIconCropRequest(
    @NotNull @Min(1) @Max(100000) Integer width,
    @NotNull @Min(1) @Max(100000) Integer height,
    @Min(0) @Max(10000) Integer centerX,
    @Min(0) @Max(10000) Integer centerY,
    @Min(1) @Max(10000) Integer radius) {}
