package com.discordia.server.adapter.in.web.dto.server;

import java.time.Instant;
import java.util.UUID;

public record AdminServerResponse(
    UUID serverId, String name, String ownerUsername, long memberCount, Instant createdAt) {}
