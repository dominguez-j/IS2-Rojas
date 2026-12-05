package com.discordia.server.adapter.in.web.dto.icon;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

@Schema(
    name = "RequestServerIconUploadRequest",
    description =
        "Archivo que se va a subir con la URL firmada y el recorte con el que se mostrará.")
public record RequestServerIconUploadRequest(
    @Schema(description = "image/png, image/jpeg o image/webp", example = "image/png") @NotBlank
        String contentType,
    @Schema(description = "Tamaño del archivo en bytes, hasta 5.000.000", example = "182044")
        @NotNull
        Long sizeBytes,
    @NotNull @Valid ServerIconCropRequest crop) {}
