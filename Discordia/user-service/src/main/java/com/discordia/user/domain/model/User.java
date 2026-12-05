package com.discordia.user.domain.model;

import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

public record User(
    String email,
    Username username,
    String password,
    AccountStatus accountStatus,
    PlatformRole platformRole,
    Instant createdAt,
    Instant updatedAt,
    Username updatedBy,
    Instant deletedAt,
    Username deletedBy) {

  public User(
      String email,
      Username username,
      String password,
      Instant createdAt,
      Instant updatedAt,
      Username updatedBy,
      Instant deletedAt,
      Username deletedBy) {
    this(
        email,
        username,
        password,
        AccountStatus.ACTIVE,
        PlatformRole.USER,
        createdAt,
        updatedAt,
        updatedBy,
        deletedAt,
        deletedBy);
  }

  public User(String email, String username, String password) {
    this(
        email,
        new Username(username),
        password,
        AccountStatus.ACTIVE,
        PlatformRole.USER,
        Instant.now().truncatedTo(ChronoUnit.MICROS),
        null,
        null,
        null,
        null);
  }
}
