package com.discordia.user.application.result;

import com.discordia.user.domain.model.valueObject.UserProfileState;
import com.discordia.user.domain.model.valueObject.UserProfileStateSource;
import java.time.Instant;
import java.util.UUID;

public record UserProfileDetails(
    UUID profileId,
    String username,
    String alias,
    String description,
    UserProfileState state,
    Instant createdAt,
    Instant updatedAt,
    Instant deletedAt,
    String email,
    String statusText,
    UserProfileStateSource stateSource) {}
