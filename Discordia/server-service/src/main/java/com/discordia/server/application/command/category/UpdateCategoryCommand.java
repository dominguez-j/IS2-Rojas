package com.discordia.server.application.command.category;

import java.util.UUID;

public record UpdateCategoryCommand(UUID categoryId, String name, Integer position) {}
