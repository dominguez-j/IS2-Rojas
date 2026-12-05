package com.discordia.server.adapter.in.web.dto.channel;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

@Schema(description = "Miembro mencionable en un canal y sus roles vigentes.")
public record InternalMentionTargetResponse(
    @Schema(description = "Username canónico del miembro", example = "lucia") String username,
    @Schema(
            description = "Nombres de los roles vigentes del miembro, sin @everyone",
            example = "[\"Moderador\"]")
        List<String> roles) {}
