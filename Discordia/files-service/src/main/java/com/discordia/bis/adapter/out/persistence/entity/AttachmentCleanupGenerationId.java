package com.discordia.bis.adapter.out.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

@Embeddable
public record AttachmentCleanupGenerationId(
    @Column(name = "upload_id") UUID uploadId, String bucket, long generation)
    implements Serializable {}
