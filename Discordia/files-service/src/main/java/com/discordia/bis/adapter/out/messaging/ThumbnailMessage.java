package com.discordia.bis.adapter.out.messaging;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** DTO del contrato público; null representa campos ausentes en fallo. */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record ThumbnailMessage(
    UUID eventId,
    String eventType,
    UUID uploadId,
    Instant completedAt,
    String outcome,
    String thumbnailBucket,
    String thumbnailObject,
    Long thumbnailGeneration,
    String contentType,
    Long sizeBytes,
    Integer width,
    Integer height,
    String reason) {}
