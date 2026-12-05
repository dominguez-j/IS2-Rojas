package com.discordia.server.application.result;

import java.time.Instant;
import java.util.UUID;

public record AdminServerSummary(
    UUID serverId, String name, String ownerUsername, long memberCount, Instant createdAt) {}
