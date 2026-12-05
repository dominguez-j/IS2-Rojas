package com.discordia.bis.adapter.out.messaging;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.UUID;

public record ValidationMessage(
    @JsonProperty("event_id") UUID eventId,
    @JsonProperty("event_type") String eventType,
    @JsonProperty("upload_id") UUID uploadId,
    String outcome,
    @JsonProperty("source_bucket") String sourceBucket,
    @JsonProperty("source_object") String sourceObject,
    @JsonProperty("source_generation") long sourceGeneration,
    @JsonProperty("uploaded_at") Instant uploadedAt,
    @JsonProperty("validated_at") Instant validatedAt,
    @JsonProperty("validated_bucket") @JsonInclude(JsonInclude.Include.NON_NULL)
        String validatedBucket,
    @JsonProperty("validated_object") @JsonInclude(JsonInclude.Include.NON_NULL)
        String validatedObject,
    @JsonProperty("validated_generation") @JsonInclude(JsonInclude.Include.NON_NULL)
        Long validatedGeneration,
    @JsonProperty("content_type") @JsonInclude(JsonInclude.Include.NON_NULL) String contentType,
    @JsonProperty("size_bytes") long sizeBytes,
    String reason) {}
