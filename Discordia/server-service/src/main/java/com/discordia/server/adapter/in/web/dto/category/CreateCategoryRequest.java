package com.discordia.server.adapter.in.web.dto.category;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

@Schema(
    name = "CreateCategoryRequest",
    description = "Datos para crear una categoría dentro de un servidor.")
public record CreateCategoryRequest(
    @Schema(description = "Identificador del servidor al que pertenece la categoría") @NotNull
        UUID serverId,
    @Schema(description = "Nombre de la categoría", example = "General")
        @NotBlank
        @Size(max = 30, message = "Category name cannot exceed 30 characters")
        String name) {}
