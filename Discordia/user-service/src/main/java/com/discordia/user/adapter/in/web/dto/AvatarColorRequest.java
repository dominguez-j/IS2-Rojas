package com.discordia.user.adapter.in.web.dto;

import jakarta.validation.constraints.*;

public record AvatarColorRequest(
    @NotBlank @Pattern(regexp = "#[0-9a-fA-F]{6}") String fallbackColor) {}
