package com.discordia.server.application.command.category;

import java.util.UUID;

public record DeleteCategoryCommand(UUID categoryId, String requesterUsername) {}
