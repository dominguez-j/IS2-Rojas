package com.discordia.server.adapter.in.web.dto.emoji;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

@Schema(
    name = "RequestEmojiUploadRequest",
    description = "Emoji a cargar y el archivo que se va a subir con la URL firmada.")
public record RequestEmojiUploadRequest(
    @Schema(description = "De 2 a 32 letras, números o guiones bajos", example = "party_parrot")
        @NotBlank
        String name,
    @Schema(description = "image/png, image/webp o image/gif", example = "image/gif") @NotBlank
        String contentType,
    @Schema(description = "Tamaño del archivo en bytes, hasta 5 MiB", example = "48213") @NotNull
        Long sizeBytes) {}
