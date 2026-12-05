package com.discordia.server.adapter.in.web.dto.moderation;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(
    name = "ServerBlockedWordsResponse",
    description = "Palabras prohibidas de un servidor, normalizadas y en orden alfabético.")
public record ServerBlockedWordsResponse(
    @Schema(description = "Palabras prohibidas", example = "[\"insulto\", \"spam\"]")
        List<String> words) {}
