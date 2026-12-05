package com.discordia.server.adapter.in.web.dto.channel;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.UUID;

@Schema(
    name = "AssignCategoryRequest",
    description = "Categoría destino de un canal. Nulo para dejarlo en la sección general.")
public record AssignCategoryRequest(
    @Schema(
            description = "Identificador de la categoría destino; nulo para la sección general",
            types = {"string", "null"})
        UUID categoryId,
    @Schema(
            description =
                "Posición destino contando solo los canales visibles para el solicitante; si se"
                    + " omite o cae más allá del último visible, se agrega al final")
        @PositiveOrZero(message = "Channel position must not be negative")
        Integer position) {}
