package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(
    name = "ResetPasswordRequest",
    description = "Datos para restablecer la contraseña mediante un token de recuperación.")
public record ResetPasswordRequest(
    @Schema(description = "Token de recuperación emitido al solicitar el restablecimiento")
        @NotBlank
        @Size(max = 128)
        String token,
    @Schema(
            description =
                "Nueva contraseña de 8 a 64 caracteres, con al menos una mayúscula, una minúscula "
                    + "y un número",
            example = "Password123")
        @NotBlank
        @Size(min = 8, max = 64)
        @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).+$")
        String newPassword) {}
