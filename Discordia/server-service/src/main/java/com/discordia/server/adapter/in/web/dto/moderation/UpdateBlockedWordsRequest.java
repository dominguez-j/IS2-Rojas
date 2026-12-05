package com.discordia.server.adapter.in.web.dto.moderation;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

@Schema(
    name = "UpdateBlockedWordsRequest",
    description = "Lista completa de palabras prohibidas que reemplaza a la actual.")
public record UpdateBlockedWordsRequest(
    @Schema(
            description =
                "Palabras prohibidas del servidor. Solo letras, sin espacios; se normalizan a "
                    + "minúsculas y se deduplican.",
            example = "[\"insulto\", \"spam\"]")
        @NotNull(message = "words is required")
        @Size(max = 200, message = "At most 200 blocked words are allowed")
        List<
                @NotBlank(message = "Blocked word must not be blank")
                @Size(max = 64, message = "Blocked word must be at most 64 characters")
                @Pattern(regexp = "\\p{L}+", message = "Blocked word must contain only letters")
                String>
            words) {}
