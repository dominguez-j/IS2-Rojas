package com.discordia.voice.adapter.out.integration;

import com.discordia.voice.application.port.out.ContactPolicyPort;
import com.discordia.voice.domain.exception.UpstreamUnavailableException;
import com.discordia.voice.domain.model.ContactPolicy;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Consulta la política de contacto de User Service con la credencial interna. La decisión de
 * bloqueo es bidireccional y no se duplica en Voice.
 */
@Component
public class UserServiceContactPolicyClient implements ContactPolicyPort {

  private static final String DM_POLICY = "/internal/users/dm-policy";

  private final RestClient usersService;
  private final String internalSecret;

  public UserServiceContactPolicyClient(
      @Qualifier("userServiceRestClient") RestClient usersServiceRestClient,
      @Value("${internal-service.secret}") String internalSecret) {
    this.usersService = usersServiceRestClient;
    this.internalSecret = internalSecret;
  }

  @Override
  public ContactPolicy check(String sender, String recipient) {
    try {
      PolicyResponse response =
          usersService
              .get()
              .uri(
                  uriBuilder ->
                      uriBuilder
                          .path(DM_POLICY)
                          .queryParam("sender", sender)
                          .queryParam("recipient", recipient)
                          .build())
              .header(HttpHeaders.AUTHORIZATION, "Internal " + internalSecret)
              .retrieve()
              .body(PolicyResponse.class);
      if (response == null) {
        throw new UpstreamUnavailableException("users-service returned an empty policy", null);
      }
      return new ContactPolicy(response.recipientExists(), response.blocked());
    } catch (RestClientException error) {
      throw new UpstreamUnavailableException("users-service request failed: " + DM_POLICY, error);
    }
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  record PolicyResponse(boolean recipientExists, boolean blocked) {}
}
