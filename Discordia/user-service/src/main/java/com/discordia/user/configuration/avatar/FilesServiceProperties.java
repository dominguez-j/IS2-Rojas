package com.discordia.user.configuration.avatar;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "avatar.files-service")
public record FilesServiceProperties(
    String uri,
    String audience,
    Duration connectTimeout,
    Duration requestTimeout,
    Integer uploadAttempts) {}
