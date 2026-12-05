package com.discordia.server.adapter.in.messaging;

import com.discordia.server.application.command.emoji.ApplyEmojiValidationCommand;
import com.discordia.server.application.service.ServerEmojiApplicationService;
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
 * Consume {@code EmojiValidationCompleted.v1} de BIS. Solo traduce el mensaje: el caso de uso
 * decide si cambia el estado. Un mensaje malformado va a la DLQ; una falla técnica (p. ej. la base)
 * se reintenta, porque no se confirma hasta que el cambio quedó guardado.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "emojis.validation.listener-enabled", havingValue = "true")
public class EmojiValidationListener {

  static final String EVENT_TYPE = "EmojiValidationCompleted.v1";

  private final ServerEmojiApplicationService emojis;
  private final ObjectMapper json;

  @RabbitListener(queues = "${emojis.validation.queue:server.emoji.validated.v1}")
  public void onValidation(Message message) {
    emojis.applyValidation(decode(message.getBody()));
  }

  ApplyEmojiValidationCommand decode(byte[] body) {
    try {
      JsonNode event = json.readTree(body);
      if (!EVENT_TYPE.equals(event.path("event_type").asString(""))) {
        throw new IllegalArgumentException("Unexpected event type");
      }
      UUID emojiId = UUID.fromString(event.path("upload_id").asString());
      return switch (event.path("outcome").asString("")) {
        case "APPROVED" ->
            new ApplyEmojiValidationCommand(
                emojiId,
                true,
                required(event, "validated_object"),
                required(event, "content_type"),
                event.path("size_bytes").asLong(),
                null);
        case "REJECTED" ->
            new ApplyEmojiValidationCommand(
                emojiId, false, null, null, 0, event.path("reason").asString(""));
        default -> throw new IllegalArgumentException("Unexpected outcome");
      };
    } catch (RuntimeException failure) {
      log.warn("emoji_validation_event_malformed");
      throw new AmqpRejectAndDontRequeueException("Malformed emoji validation event", failure);
    }
  }

  private static String required(JsonNode event, String field) {
    String value = event.path(field).asString("");
    if (value.isBlank()) throw new IllegalArgumentException("Missing " + field);
    return value;
  }
}
