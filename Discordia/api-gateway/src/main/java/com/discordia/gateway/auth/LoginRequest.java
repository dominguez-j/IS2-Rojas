package com.discordia.gateway.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
    @NotBlank @Size(max = 40) String identifier, @NotBlank @Size(max = 1024) String password) {}
