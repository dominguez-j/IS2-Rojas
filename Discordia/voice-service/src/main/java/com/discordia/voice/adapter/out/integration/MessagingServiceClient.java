package com.discordia.voice.adapter.out.integration;

import com.discordia.voice.application.port.out.ConversationDirectoryPort;
import com.discordia.voice.domain.exception.ConversationNotFoundException;
import com.discordia.voice.domain.exception.UpstreamUnavailableException;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Consulta a messaging-service con el token del propio usuario para saber quién es la otra persona
 * de una conversación directa. Así solo pueden llamarse los dos participantes de la DM.
 */
@Component
public class MessagingServiceClient implements ConversationDirectoryPort {

  private static final String CONVERSATIONS = "/api/v1/conversations";

  private final RestClient messagingService;

  public MessagingServiceClient(
      @Qualifier("messagingServiceRestClient") RestClient messagingServiceRestClient) {
    this.messagingService = messagingServiceRestClient;
  }

  @Override
  public String peerOf(UUID conversationId, String accessToken) {
    return conversations(accessToken).stream()
        .filter(conversation -> conversationId.equals(conversation.id()))
        .map(ConversationSummary::participantUsername)
        .filter(username -> username != null)
        .findFirst()
        .orElseThrow(
            () ->
                new ConversationNotFoundException("Conversation " + conversationId + " not found"));
  }

  private List<ConversationSummary> conversations(String accessToken) {
    try {
      ConversationList body =
          messagingService
              .get()
              .uri(CONVERSATIONS)
              .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
              .retrieve()
              .body(ConversationList.class);
      return body == null || body.items() == null ? List.of() : body.items();
    } catch (RestClientException error) {
      throw new UpstreamUnavailableException(
          "messaging-service request failed: " + CONVERSATIONS, error);
    }
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  record ConversationList(List<ConversationSummary> items) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record ConversationSummary(UUID id, String participantUsername) {}
}
