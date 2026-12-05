package com.discordia.server.adapter.in.web.dto.member;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "BanMemberRequest", description = "Usuario que se banea del servidor de la ruta.")
public record BanMemberRequest(
    @Schema(
            description =
                "Username del usuario que se banea; se expulsa y no puede volver a entrar",
            example = "mateo")
        @NotBlank(message = "Username is required")
        String username,
    @Size(max = 280, message = "Reason cannot exceed 280 characters") String reason) {
  public BanMemberRequest(String username) {
    this(username, null);
  }
}
