package com.discordia.user.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(
    name = "UpdateUserRequest",
    description = "Campos mutables de una cuenta de usuario. El email es opcional.")
public record UpdateUserRequest(
    @Schema(description = "Nuevo email de la cuenta", example = "owner@example.com")
        @Email(message = "Invalid email format")
        @Size(max = 40, message = "Email must not exceed 40 characters")
        @Pattern(regexp = "[^\\x00]*", message = "Email must not contain null characters")
        String email) {}
