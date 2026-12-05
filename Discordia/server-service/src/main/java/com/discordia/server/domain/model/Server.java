package com.discordia.server.domain.model;

import java.time.Instant;
import java.util.UUID;

public record Server(
    UUID serverId,
    String name,
    String description,
    String ownerUsername,
    Long defaultRoleId,
    Instant createdAt,
    String createdBy,
    Instant updatedAt,
    String updatedBy,
    Instant deletedAt,
    String deletedBy) {

  public Server {
    ownerUsername = new Username(ownerUsername).value();
  }

  public static Server create(String name, String description, String ownerUsername) {
    Instant now = Instant.now();
    return new Server(
        null,
        name,
        description,
        ownerUsername,
        null,
        now,
        ownerUsername,
        now,
        ownerUsername,
        null,
        null);
  }

  /** El propietario anterior conserva su membresía: deja de ser dueño, no de pertenecer. */
  public Server transferOwnershipTo(String newOwnerUsername, Instant now) {
    String newOwner = new Username(newOwnerUsername).value();
    return new Server(
        serverId,
        name,
        description,
        newOwner,
        defaultRoleId,
        createdAt,
        createdBy,
        now,
        newOwner,
        deletedAt,
        deletedBy);
  }
}
