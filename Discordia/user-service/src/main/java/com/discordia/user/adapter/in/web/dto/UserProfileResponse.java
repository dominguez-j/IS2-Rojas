package com.discordia.user.adapter.in.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

@Schema(name = "UserProfileResponse", description = "Perfil público de un usuario de Discordia.")
public record UserProfileResponse(
    @Schema(description = "Identificador del perfil") UUID profileId,
    @Schema(description = "Username normalizado del propietario", example = "testuser")
        String username,
    @Schema(description = "Alias público repetible", example = "Test User") String alias,
    @Schema(description = "Descripción pública del perfil") String description,
    @Schema(description = "Estado visible del perfil", example = "IDLE") String state,
    @Schema(description = "Texto de estado personalizado (statusText)") String statusText,
    @Schema(description = "Metadatos temporales del perfil") ProfileMetadataResponse metadata,
    @Schema(
            description = "Se incluye únicamente cuando quien consulta es propietario del perfil",
            example = "owner@example.com")
        @JsonInclude(JsonInclude.Include.NON_NULL)
        String email,
    @Schema(
            description =
                "Origen del estado (MANUAL o INACTIVITY). Se incluye únicamente cuando quien"
                    + " consulta es propietario del perfil",
            example = "MANUAL")
        @JsonInclude(JsonInclude.Include.NON_NULL)
        String stateSource) {}
