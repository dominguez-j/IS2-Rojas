package com.discordia.user.adapter.in.web.dto;

import com.discordia.user.domain.model.valueObject.Username;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(
    name = "CreateUserRequest",
    description = "Datos para crear una cuenta de usuario con su perfil inicial.")
public record CreateUserRequest(
    @Schema(example = "owner@example.com")
        @NotBlank
        @Email
        @Size(max = com.discordia.user.domain.model.valueObject.Email.MAX_LENGTH)
        String email,
    @Schema(
            description = "Identificador único normalizado en minúsculas; no es el alias",
            example = "testuser")
        @NotBlank
        @Size(min = Username.MIN_LENGTH, max = Username.MAX_LENGTH)
        String username,
    @Schema(
            description =
                "De 8 a 64 caracteres, con al menos una mayúscula, una minúscula y un número",
            example = "Password123")
        @NotBlank
        @Size(min = 8, max = 64)
        @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)[^\\u0000]+$")
        String password) {}
