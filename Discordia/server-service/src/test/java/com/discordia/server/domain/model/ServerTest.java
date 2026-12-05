package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ServerTest {

  @Test
  void shouldInstantiateServerRecordDirectly() {
    Instant now = Instant.now();
    UUID serverId = UUID.fromString("00000000-0000-0000-0000-000000000001");
    String ownerUsername = "ownerusername";
    Server server =
        new Server(
            serverId,
            "Dev Community",
            "Coding server",
            ownerUsername,
            null,
            now,
            ownerUsername,
            now,
            ownerUsername,
            now,
            null);

    assertThat(server.serverId()).isEqualTo(serverId);
    assertThat(server.name()).isEqualTo("Dev Community");
    assertThat(server.description()).isEqualTo("Coding server");
    assertThat(server.ownerUsername()).isEqualTo(ownerUsername);
    assertThat(server.createdAt()).isEqualTo(now);
    assertThat(server.updatedAt()).isEqualTo(now);
    assertThat(server.updatedBy()).isEqualTo(ownerUsername);
    assertThat(server.deletedAt()).isEqualTo(now);
    assertThat(server.deletedBy()).isNull();
  }

  @Test
  void shouldCreateNewServerUsingFactoryMethod() {
    Instant before = Instant.now();
    String ownerUsername = "ownerusername";
    Server server = Server.create("Dev Community", "Coding server", ownerUsername);
    Instant after = Instant.now();

    assertThat(server.serverId()).isNull();
    assertThat(server.name()).isEqualTo("Dev Community");
    assertThat(server.description()).isEqualTo("Coding server");
    assertThat(server.ownerUsername()).isEqualTo(ownerUsername);
    assertThat(server.createdAt()).isNotNull().isBetween(before, after);
    assertThat(server.updatedAt()).isNotNull().isBetween(before, after);
    assertThat(server.updatedBy()).isEqualTo(ownerUsername);
    assertThat(server.deletedAt()).isNull();
    assertThat(server.deletedBy()).isNull();
  }

  @Test
  void transferOwnershipChangesOnlyTheOwnerAndAudit() {
    Instant createdAt = Instant.parse("2026-10-01T10:00:00Z");
    Instant transferredAt = Instant.parse("2026-10-02T10:00:00Z");
    UUID serverId = UUID.fromString("00000000-0000-0000-0000-000000000001");
    Server server =
        new Server(
            serverId,
            "Dev Community",
            "Coding server",
            "owner",
            7L,
            createdAt,
            "owner",
            createdAt,
            "owner",
            null,
            null);

    Server transferred = server.transferOwnershipTo("JUAN", transferredAt);

    assertThat(transferred.ownerUsername()).isEqualTo("juan");
    assertThat(transferred.updatedAt()).isEqualTo(transferredAt);
    assertThat(transferred.updatedBy()).isEqualTo("juan");
    assertThat(transferred.serverId()).isEqualTo(serverId);
    assertThat(transferred.name()).isEqualTo("Dev Community");
    assertThat(transferred.defaultRoleId()).isEqualTo(7L);
    assertThat(transferred.createdBy()).isEqualTo("owner");
    assertThat(transferred.createdAt()).isEqualTo(createdAt);
  }
}
