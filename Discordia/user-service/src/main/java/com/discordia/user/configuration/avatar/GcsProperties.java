package com.discordia.user.configuration.avatar;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Configuración del firmante local; no se exige en el modo de firma remota. */
@ConfigurationProperties(prefix = "gcs")
public record GcsProperties(
    String pendingBucket, String validatedBucket, String signerServiceAccount) {}
