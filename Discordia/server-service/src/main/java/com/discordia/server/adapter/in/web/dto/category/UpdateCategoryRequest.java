package com.discordia.server.adapter.in.web.dto.category;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

@Schema(
    name = "UpdateCategoryRequest",
    description = "Campos mutables de una categoría. Todos los campos son opcionales.")
public record UpdateCategoryRequest(
    @Schema(description = "Nuevo nombre de la categoría", example = "Off-topic")
        @Size(min = 1, max = 30, message = "Category name must be between 1 and 30 characters")
        String name,
    @Schema(description = "Nueva posición de la categoría dentro del servidor")
        @PositiveOrZero(message = "Category position must not be negative")
        Integer position) {}
