package com.discordia.user.configuration.avatar;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "avatar-local")
public record AvatarLocalProperties(
    Boolean enabled, String storageDir, String publicBaseUrl, String corsOrigins, Long maxBytes) {}
