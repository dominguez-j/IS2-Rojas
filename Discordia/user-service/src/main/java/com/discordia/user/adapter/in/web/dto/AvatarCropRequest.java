package com.discordia.user.adapter.in.web.dto;

import com.discordia.user.adapter.in.web.mapper.CropIntegerDeserializer;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.annotation.JsonDeserialize;

@Schema(
    types = {"object", "null"},
    description =
        "Dimensiones declaradas; centros y radio en escala entera 0..10000. Radio relativo a la mitad del lado menor.")
public record AvatarCropRequest(
    @JsonDeserialize(using = CropIntegerDeserializer.class) @NotNull @Min(1) @Max(100000)
        Integer width,
    @JsonDeserialize(using = CropIntegerDeserializer.class) @NotNull @Min(1) @Max(100000)
        Integer height,
    @JsonDeserialize(using = CropIntegerDeserializer.class) @Min(0) @Max(10000) Integer centerX,
    @JsonDeserialize(using = CropIntegerDeserializer.class) @Min(0) @Max(10000) Integer centerY,
    @JsonDeserialize(using = CropIntegerDeserializer.class) @Min(1) @Max(10000) Integer radius) {}
