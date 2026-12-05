package com.discordia.user.adapter.in.web.dto;

import java.time.Instant;

public record BlockedUserResponse(String username, Instant createdAt) {}
