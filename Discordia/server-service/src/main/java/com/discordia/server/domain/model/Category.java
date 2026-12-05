package com.discordia.server.domain.model;

import com.discordia.server.domain.exception.category.CategoryNameInvalidException;
import java.time.Instant;
import java.util.UUID;

public record Category(
    UUID categoryId,
    UUID serverId,
    String name,
    int position,
    Instant createdAt,
    String createdBy,
    Instant updatedAt,
    String updatedBy,
    Instant deletedAt,
    String deletedBy) {

  public static final int MAX_NAME_LENGTH = 30;

  public Category {
    if (name != null) {
      name = name.trim();
    }
  }

  public static Category create(UUID serverId, String name, int position, String actorUsername) {
    String actor = new Username(actorUsername).value();
    Instant now = Instant.now();
    return new Category(
        null, serverId, validName(name), position, now, actor, now, actor, null, null);
  }

  public Category rename(String newName, String actorUsername) {
    String actor = new Username(actorUsername).value();
    return new Category(
        categoryId,
        serverId,
        validName(newName),
        position,
        createdAt,
        createdBy,
        Instant.now(),
        actor,
        deletedAt,
        deletedBy);
  }

  public Category withPosition(int newPosition, String actorUsername) {
    String actor = new Username(actorUsername).value();
    return new Category(
        categoryId,
        serverId,
        name,
        newPosition,
        createdAt,
        createdBy,
        Instant.now(),
        actor,
        deletedAt,
        deletedBy);
  }

  private static String validName(String name) {
    String trimmed = name == null ? null : name.trim();
    if (trimmed == null || trimmed.isEmpty() || trimmed.length() > MAX_NAME_LENGTH) {
      throw new CategoryNameInvalidException(
          "Category name must be between 1 and " + MAX_NAME_LENGTH + " characters");
    }
    return trimmed;
  }
}
