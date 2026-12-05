package com.discordia.server.application.result.icon;

import java.time.Instant;
import java.util.Map;

/** URL firmada de carga y los headers que el cliente debe mandar tal cual en el {@code PUT}. */
public record SignedServerIconUpload(String url, Map<String, String> headers, Instant expiresAt) {}
