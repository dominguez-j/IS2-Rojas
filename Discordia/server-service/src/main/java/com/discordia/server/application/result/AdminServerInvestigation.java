package com.discordia.server.application.result;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AdminServerInvestigation(
    UUID serverId,
    String name,
    String description,
    String ownerUsername,
    long memberCount,
    Instant createdAt,
    List<UUID> channelIds,
    List<AdminInvestigationReport> reports) {}
