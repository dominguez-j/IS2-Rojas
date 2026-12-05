package com.discordia.user.application.command.createprofile;

import java.time.Instant;
import lombok.Builder;

@Builder
public record CreateUserProfileCommand(String username, Instant createdAt) {}
