package com.discordia.server.application.result.icon;

import java.time.Instant;

/** URL firmada de lectura y cuándo vence; el cliente la puede cachear hasta entonces. */
public record SignedServerIconRead(String url, Instant expiresAt) {}
