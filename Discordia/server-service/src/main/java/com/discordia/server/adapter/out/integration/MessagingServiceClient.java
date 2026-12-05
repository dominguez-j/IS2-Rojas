package com.discordia.server.adapter.out.integration;

import com.discordia.server.application.port.out.MessageDeletionPort;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Cliente HTTP para interactuar con Messaging Service. Usa la credencial interna para
 * autenticaci\u00f3n.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class MessagingServiceClient implements MessageDeletionPort {

  private final HttpClient httpClient;

  @Value("${messaging-service.uri:http://localhost:8080}")
  private String messagingServiceUri;

  @Value("${internal.service.secret:dev-internal-service-secret-change-me-32b}")
  private String internalSecret;

  private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);

  @Override
  public boolean deleteMessage(UUID messageId, UUID channelId, String requesterUsername) {
    String url =
        String.format(
            "%s/internal/messages/%s/delete?requester_username=%s",
            messagingServiceUri, messageId.toString(), requesterUsername);

    try {
      HttpRequest request =
          HttpRequest.newBuilder()
              .uri(URI.create(url))
              .POST(HttpRequest.BodyPublishers.noBody())
              .header("Authorization", "Internal " + internalSecret)
              .timeout(REQUEST_TIMEOUT)
              .build();

      HttpResponse<String> response = httpClient.send(request, BodyHandlers.ofString());

      if (response.statusCode() == 200) {
        log.info(
            "Message {} deleted successfully by {} in channel {}",
            messageId,
            requesterUsername,
            channelId);
        return true;
      } else if (response.statusCode() == 404) {
        log.warn("Message {} not found", messageId);
        return false;
      } else if (response.statusCode() == 403) {
        log.warn("No permission to delete message {}: {}", messageId, response.body());
        return false;
      } else {
        log.error(
            "Failed to delete message {}: HTTP {} - {}",
            messageId,
            response.statusCode(),
            response.body());
        return false;
      }
    } catch (Exception e) {
      log.error(
          "Error calling Messaging Service to delete message {}: {}", messageId, e.getMessage());
      return false;
    }
  }
}
