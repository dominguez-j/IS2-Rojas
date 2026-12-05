package com.discordia.server.adapter.in.messaging;

import com.discordia.server.application.command.icon.ApplyServerIconValidationCommand;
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
 * Consume {@code ServerIconValidationCompleted.v1} de BIS. Solo traduce el mensaje: el caso de uso
 * decide si cambia el estado. Un mensaje malformado va a la DLQ; una falla técnica se reintenta.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "server-icons.messaging.listener-enabled", havingValue = "true")
public class ServerIconValidationListener {

  static final String EVENT_TYPE = "ServerIconValidationCompleted.v1";

  private final ServerIconApplicationService icons;
  private final ObjectMapper json;

  @RabbitListener(
      queues = "${server-icons.messaging.validation-queue:server.server-icon.validated.v1}")
  public void onValidation(Message message) {
    icons.applyValidation(decode(message.getBody()));
  }

  ApplyServerIconValidationCommand decode(byte[] body) {
    try {
      JsonNode event = json.readTree(body);
      if (!EVENT_TYPE.equals(event.path("event_type").asString(""))) {
        throw new IllegalArgumentException("Unexpected event type");
      }
      UUID uploadId = UUID.fromString(event.path("upload_id").asString());
      return switch (event.path("outcome").asString("")) {
        case "APPROVED" ->
            new ApplyServerIconValidationCommand(
                uploadId,
                true,
                required(event, "validated_object"),
                required(event, "content_type"),
                event.path("size_bytes").asLong(),
                null);
        case "REJECTED" ->
            new ApplyServerIconValidationCommand(
                uploadId, false, null, null, 0, event.path("reason").asString(""));
        default -> throw new IllegalArgumentException("Unexpected outcome");
      };
    } catch (RuntimeException failure) {
      log.warn("server_icon_validation_event_malformed");
      throw new AmqpRejectAndDontRequeueException(
          "Malformed server icon validation event", failure);
    }
  }

  private static String required(JsonNode event, String field) {
    String value = event.path(field).asString("");
    if (value.isBlank()) throw new IllegalArgumentException("Missing " + field);
    return value;
  }
}
