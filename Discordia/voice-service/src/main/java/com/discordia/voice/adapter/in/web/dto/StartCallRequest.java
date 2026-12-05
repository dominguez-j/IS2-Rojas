package com.discordia.voice.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

@Schema(
    name = "StartCallRequest",
    description = "Pedido para llamar a la otra persona de una conversación directa.")
public record StartCallRequest(
    @Schema(description = "Conversación directa en la que se llama") @NotNull UUID conversationId,
    @Schema(description = "true si la llamada arranca con video") boolean video) {}
