package com.discordia.user.application.result;

import java.time.Instant;

public record SignedDownloadUrl(String url, Instant expiresAt) {}
