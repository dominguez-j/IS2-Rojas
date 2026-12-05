package com.discordia.server.adapter.out.storage;

import com.google.auth.oauth2.ExternalAccountSupplierContext;
import com.google.auth.oauth2.IdentityPoolSubjectTokenSupplier;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import tools.jackson.databind.ObjectMapper;

/**
 * Token de Azure de la identidad administrada de la container app, que Google STS acepta como
 * sujeto de la identidad federada. Container Apps no expone el IMDS clásico de Azure, sino el
 * endpoint de {@code IDENTITY_ENDPOINT} con el header {@code X-IDENTITY-HEADER}.
 */
public final class AzureManagedIdentityTokenSupplier implements IdentityPoolSubjectTokenSupplier {
  private static final long serialVersionUID = 1L;
  private static final String API_VERSION = "2019-08-01";

  private final transient HttpClient http;
  private final transient ObjectMapper json;
  private final URI endpoint;
  private final String identityHeader;
  private final Duration timeout;

  public AzureManagedIdentityTokenSupplier(
      HttpClient http,
      ObjectMapper json,
      String identityEndpoint,
      String identityHeader,
      String resource,
      String clientId,
      Duration timeout) {
    this.http = http;
    this.json = json;
    this.identityHeader = identityHeader;
    this.timeout = timeout;
    var query = new StringBuilder("api-version=").append(API_VERSION);
    query.append("&resource=").append(encode(resource));
    if (clientId != null && !clientId.isBlank()) {
      query.append("&client_id=").append(encode(clientId));
    }
    var separator = identityEndpoint.contains("?") ? "&" : "?";
    this.endpoint = URI.create(identityEndpoint + separator + query);
  }

  @Override
  public String getSubjectToken(ExternalAccountSupplierContext context) throws IOException {
    var request =
        HttpRequest.newBuilder(endpoint)
            .timeout(timeout)
            .header("X-IDENTITY-HEADER", identityHeader)
            .GET()
            .build();
    HttpResponse<String> response;
    try {
      response = http.send(request, HttpResponse.BodyHandlers.ofString());
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IOException("Interrupted while requesting the Azure managed identity token");
    }
    if (response.statusCode() < 200 || response.statusCode() >= 300) {
      throw new IOException(
          "Azure managed identity endpoint responded with status " + response.statusCode());
    }
    String token;
    try {
      token = json.readTree(response.body()).path("access_token").asString("");
    } catch (RuntimeException invalid) {
      throw new IOException("Azure managed identity endpoint returned an invalid body", invalid);
    }
    if (token.isBlank()) {
      throw new IOException("Azure managed identity endpoint returned no access token");
    }
    return token;
  }

  private static String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8);
  }
}
