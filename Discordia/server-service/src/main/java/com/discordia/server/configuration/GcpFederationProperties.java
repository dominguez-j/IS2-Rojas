package com.discordia.server.configuration;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Identidad federada de Azure en Google Cloud. Fuera de GCP no hay credenciales de Google por
 * defecto: la identidad administrada de la container app obtiene un token de Azure y Google STS lo
 * cambia por uno de Google. Sin {@code workloadIdentityProvider} se usan las Application Default
 * Credentials, como en Cloud Run.
 *
 * <p>{@code identityEndpoint} e {@code identityHeader} los inyecta Container Apps cuando la app
 * tiene una identidad administrada asignada.
 */
@ConfigurationProperties(prefix = "gcp.federation")
public record GcpFederationProperties(
    String workloadIdentityProvider,
    String azureResource,
    String azureClientId,
    String identityEndpoint,
    String identityHeader,
    String stsUri,
    Duration requestTimeout) {

  public GcpFederationProperties {
    stsUri = blank(stsUri) ? "https://sts.googleapis.com/v1/token" : stsUri;
    requestTimeout = requestTimeout == null ? Duration.ofSeconds(5) : requestTimeout;
  }

  public boolean enabled() {
    return !blank(workloadIdentityProvider);
  }

  /** Falla con el nombre de la variable que falta, para que el error se pueda diagnosticar. */
  public void requireComplete() {
    require(azureResource, "AZURE_FEDERATED_TOKEN_RESOURCE");
    require(identityEndpoint, "IDENTITY_ENDPOINT");
    require(identityHeader, "IDENTITY_HEADER");
  }

  private static void require(String value, String name) {
    if (blank(value)) {
      throw new IllegalStateException(name + " is required for the GCP federated identity");
    }
  }

  private static boolean blank(String value) {
    return value == null || value.isBlank();
  }
}
