package com.discordia.bis.application.model.valueObject;

import java.time.Instant;
import java.util.UUID;
import lombok.Builder;

@Builder
public record OutboxEntry(
    UUID eventId,
    String resultKey,
    String eventType,
    String exchangeName,
    String routingKey,
    String payload,
    OutboxState state,
    Instant createdAt,
    Instant sentAt) {}
