package com.discordia.server.adapter.in.messaging;

import com.discordia.server.application.command.icon.ApplyServerIconThumbnailCommand;
import com.discordia.server.application.service.ServerIconApplicationService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Consume {@code ServerIconThumbnailCompleted.v1} de BIS: {@code AVAILABLE} con el objeto de la
 * miniatura o {@code FAILED}, que es terminal. Un mensaje malformado va a la DLQ.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "server-icons.messaging.listener-enabled", havingValue = "true")
public class ServerIconThumbnailListener {

  static final String EVENT_TYPE = "ServerIconThumbnailCompleted.v1";

  private final ServerIconApplicationService icons;
  private final ObjectMapper json;

  @RabbitListener(
      queues = "${server-icons.messaging.thumbnail-queue:server.server-icon.thumbnail.v1}")
  public void onThumbnail(Message message) {
    icons.applyThumbnail(decode(message.getBody()));
  }

  ApplyServerIconThumbnailCommand decode(byte[] body) {
    try {
      JsonNode event = json.readTree(body);
      if (!EVENT_TYPE.equals(event.path("event_type").asString(""))) {
        throw new IllegalArgumentException("Unexpected event type");
      }
      UUID uploadId = UUID.fromString(event.path("upload_id").asString());
      return switch (event.path("outcome").asString("")) {
        case "AVAILABLE" -> {
          String object = event.path("thumbnail_object").asString("");
          if (object.isBlank()) throw new IllegalArgumentException("Missing thumbnail_object");
          yield new ApplyServerIconThumbnailCommand(uploadId, true, object);
        }
        case "FAILED" -> new ApplyServerIconThumbnailCommand(uploadId, false, null);
        default -> throw new IllegalArgumentException("Unexpected outcome");
      };
    } catch (RuntimeException failure) {
      log.warn("server_icon_thumbnail_event_malformed");
      throw new AmqpRejectAndDontRequeueException("Malformed server icon thumbnail event", failure);
    }
  }
}
