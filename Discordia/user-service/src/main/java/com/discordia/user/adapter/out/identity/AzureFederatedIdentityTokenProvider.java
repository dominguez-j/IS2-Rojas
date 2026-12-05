package com.discordia.user.adapter.out.identity;

import com.discordia.user.application.exception.ServiceIdentityUnavailableException;
import com.discordia.user.application.port.out.ServiceIdentityTokenProvider;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Obtiene ID tokens mediante identidad administrada de Azure, Google STS e IAM Credentials. */
@RequiredArgsConstructor
public final class AzureFederatedIdentityTokenProvider implements ServiceIdentityTokenProvider {
  private static final Duration REFRESH_MARGIN = Duration.ofSeconds(60);
  private static final String TOKEN_EXCHANGE = "urn:ietf:params:oauth:grant-type:token-exchange";
  private static final String ACCESS_TOKEN = "urn:ietf:params:oauth:token-type:access_token";
  private static final String JWT_TOKEN = "urn:ietf:params:oauth:token-type:jwt";
  private static final String CLOUD_PLATFORM = "https://www.googleapis.com/auth/cloud-platform";

  private final HttpClient http;
  private final ObjectMapper json;
  private final URI identityEndpoint;
  private final String identityHeader;
  private final String azureClientId;
  private final String azureResource;
  private final URI stsUri;
  private final URI iamCredentialsUri;
  private final String workloadIdentityProvider;
  private final String serviceAccount;
  private final Duration requestTimeout;
  private final Map<String, CachedToken> cache = new ConcurrentHashMap<>();

  @Override
  public String idTokenFor(URI audience) {
    if (audience == null || audience.getScheme() == null || audience.getHost() == null) {
      throw new ServiceIdentityUnavailableException("Invalid service audience");
    }
    return cache
        .compute(
            audience.toString(),
            (key, cached) -> {
              if (cached != null
                  && Instant.now().isBefore(cached.expiresAt().minus(REFRESH_MARGIN))) {
                return cached;
              }
              return fetch(audience);
            })
        .token();
  }

  private CachedToken fetch(URI audience) {
    try {
      var azureToken = azureToken();
      var federatedToken = exchange(azureToken);
      var idToken = generateIdToken(federatedToken, audience);
      var expiration = expiration(idToken);
      return new CachedToken(idToken, expiration);
    } catch (ServiceIdentityUnavailableException failure) {
      throw failure;
    } catch (RuntimeException failure) {
      throw new ServiceIdentityUnavailableException(failure);
    }
  }

  private String azureToken() {
    var query = new StringBuilder("api-version=2019-08-01");
    query.append("&resource=").append(encode(azureResource));
    if (azureClientId != null && !azureClientId.isBlank()) {
      query.append("&client_id=").append(encode(azureClientId));
    }
    var request =
        HttpRequest.newBuilder(withQuery(identityEndpoint, query.toString()))
            .timeout(requestTimeout)
            .header("X-IDENTITY-HEADER", identityHeader)
            .GET()
            .build();
    var response = send(request);
    return requiredText(response, "access_token");
  }

  private String exchange(String azureToken) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("audience", workloadIdentityProvider);
    body.put("grantType", TOKEN_EXCHANGE);
    body.put("requestedTokenType", ACCESS_TOKEN);
    body.put("scope", CLOUD_PLATFORM);
    body.put("subjectTokenType", JWT_TOKEN);
    body.put("subjectToken", azureToken);
    var request =
        HttpRequest.newBuilder(stsUri)
            .timeout(requestTimeout)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(write(body)))
            .build();
    return requiredText(send(request), "access_token");
  }

  private String generateIdToken(String federatedToken, URI audience) {
    var path = "/projects/-/serviceAccounts/" + encode(serviceAccount) + ":generateIdToken";
    var endpoint = URI.create(stripTrailingSlash(iamCredentialsUri.toString()) + path);
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("audience", audience.toString());
    body.put("includeEmail", true);
    var request =
        HttpRequest.newBuilder(endpoint)
            .timeout(requestTimeout)
            .header("Authorization", "Bearer " + federatedToken)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(write(body)))
            .build();
    return requiredText(send(request), "token");
  }

  private JsonNode send(HttpRequest request) {
    try {
      var response = http.send(request, HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() < 200 || response.statusCode() >= 300) {
        throw new ServiceIdentityUnavailableException(
            "Service identity request was rejected with status " + response.statusCode());
      }
      return json.readTree(response.body());
    } catch (IOException failure) {
      throw new ServiceIdentityUnavailableException(failure);
    } catch (InterruptedException failure) {
      Thread.currentThread().interrupt();
      throw new ServiceIdentityUnavailableException(failure);
    }
  }

  private String requiredText(JsonNode body, String field) {
    var value = body.path(field).asString("");
    if (value.isBlank())
      throw new ServiceIdentityUnavailableException("Incomplete identity response");
    return value;
  }

  private Instant expiration(String idToken) {
    try {
      var parts = idToken.split("\\.");
      if (parts.length < 2) throw new IllegalArgumentException("Invalid ID token");
      var payload = json.readTree(Base64.getUrlDecoder().decode(parts[1]));
      long exp = payload.path("exp").asLong(0);
      if (exp < 1) throw new IllegalArgumentException("Missing ID token expiration");
      return Instant.ofEpochSecond(exp);
    } catch (RuntimeException failure) {
      throw new ServiceIdentityUnavailableException(failure);
    }
  }

  private String write(Object value) {
    try {
      return json.writeValueAsString(value);
    } catch (RuntimeException failure) {
      throw new ServiceIdentityUnavailableException(failure);
    }
  }

  private static String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8);
  }

  private static URI withQuery(URI base, String query) {
    var separator = base.getRawQuery() == null ? "?" : "&";
    return URI.create(base.toString() + separator + query);
  }

  private static String stripTrailingSlash(String value) {
    return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
  }

  private record CachedToken(String token, Instant expiresAt) {}
}
