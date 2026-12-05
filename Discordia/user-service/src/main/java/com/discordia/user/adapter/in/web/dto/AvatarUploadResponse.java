package com.discordia.user.adapter.in.web.dto;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record AvatarUploadResponse(
    UUID uploadId, String method, String url, Instant expiresAt, Map<String, String> headers) {}
