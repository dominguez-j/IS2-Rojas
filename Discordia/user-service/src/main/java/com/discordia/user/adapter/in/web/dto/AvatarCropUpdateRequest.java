package com.discordia.user.adapter.in.web.dto;

import com.discordia.user.adapter.in.web.mapper.CropIntegerDeserializer;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import tools.jackson.databind.annotation.JsonDeserialize;

/** Todos los campos se reemplazan juntos y solo sobre el avatar vigente identificado. */
public record AvatarCropUpdateRequest(
    @NotNull UUID uploadId,
    @JsonDeserialize(using = CropIntegerDeserializer.class) @NotNull @Min(1) @Max(100000)
        Integer width,
    @JsonDeserialize(using = CropIntegerDeserializer.class) @NotNull @Min(1) @Max(100000)
        Integer height,
    @JsonDeserialize(using = CropIntegerDeserializer.class) @Min(0) @Max(10000) Integer centerX,
    @JsonDeserialize(using = CropIntegerDeserializer.class) @Min(0) @Max(10000) Integer centerY,
    @JsonDeserialize(using = CropIntegerDeserializer.class) @Min(1) @Max(10000) Integer radius) {}
