package com.discordia.user.domain.model.valueObject;

import java.time.Instant;

public record ProfileMetadata(CreationDate createdAt, Instant updatedAt, Instant deletedAt) {
  public ProfileMetadata {
    if (createdAt == null) {
      throw new IllegalArgumentException("Profile creation date cannot be empty");
    }
  }

  public ProfileMetadata updatedAt(Instant instant) {
    return new ProfileMetadata(createdAt, instant, deletedAt);
  }

  public ProfileMetadata deletedAt(Instant instant) {
    return new ProfileMetadata(createdAt, updatedAt, instant);
  }
}
