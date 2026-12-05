package com.discordia.server.application.command.category;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record CreateCategoryCommand(@NotNull UUID serverId, @NotBlank String name) {}
