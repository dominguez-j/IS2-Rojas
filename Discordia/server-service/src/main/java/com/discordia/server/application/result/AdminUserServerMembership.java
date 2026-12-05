package com.discordia.server.application.result;

import java.time.Instant;
import java.util.UUID;

public record AdminUserServerMembership(
    UUID serverId, String name, String ownerUsername, Instant joinedAt) {}
