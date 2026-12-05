package com.discordia.voice.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(
    name = "VoiceTokenResponse",
    description = "Acceso a la sala de LiveKit de un canal de voz.")
public record VoiceTokenResponse(
    @Schema(description = "URL de LiveKit a la que se conecta el cliente") String url,
    @Schema(description = "Token de acceso a la sala del canal") String token) {}
