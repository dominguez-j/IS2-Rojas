package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(
    name = "PasswordRecoveryRequest",
    description = "Solicitud de inicio de recuperación de contraseña para un email registrado.")
public record PasswordRecoveryRequest(
    @Schema(description = "Email de la cuenta a recuperar", example = "owner@example.com")
        @NotBlank
        @Email
        @Size(max = 40)
        String email) {}
