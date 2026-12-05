package com.discordia.user.configuration.avatar;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "avatar.federated-identity")
public record FederatedIdentityProperties(
    String azureClientId,
    String azureResource,
    String gcpWorkloadIdentityProvider,
    String gcpServiceAccount,
    String stsUri,
    String iamCredentialsUri,
    Duration requestTimeout) {}
