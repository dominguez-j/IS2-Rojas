package com.discordia.server.adapter.in.web.dto.member;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

@Schema(
    name = "MuteMemberRequest",
    description = "Usuario que se silencia y la duración del silencio.")
public record MuteMemberRequest(
    @Schema(description = "Username del usuario que se silencia", example = "mateo")
        @NotBlank(message = "Username is required")
        String username,
    @Schema(description = "Duración del silencio en segundos (máximo una semana)", example = "600")
        @Positive(message = "Duration must be positive")
        @Max(value = 604800, message = "Duration must be at most one week")
        long durationSeconds,
    @Size(max = 280, message = "Reason cannot exceed 280 characters") String reason) {
  public MuteMemberRequest(String username, long durationSeconds) {
    this(username, durationSeconds, null);
  }
}
