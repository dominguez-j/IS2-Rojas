package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.time.Instant;
import java.util.UUID;

public record DeletionResult(
    UUID deletionId, UUID uploadId, long latestRequestNo, Instant completedAt, UploadKind kind) {}
