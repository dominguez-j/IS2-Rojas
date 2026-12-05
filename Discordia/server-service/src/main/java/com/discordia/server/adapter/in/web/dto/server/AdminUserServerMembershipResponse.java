package com.discordia.server.adapter.in.web.dto.server;

import java.time.Instant;
import java.util.UUID;

public record AdminUserServerMembershipResponse(
    UUID serverId, String name, String ownerUsername, Instant joinedAt) {}
