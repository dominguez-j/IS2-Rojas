package com.discordia.server.adapter.in.messaging;

import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.OffsetDateTime;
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
 * Consume {@code moderation.message_deleted} de Messaging Service y lo registra en el log de
 * auditoría de moderación. Solo traduce el mensaje: un evento malformado o sin autor válido va a la
 * DLQ en vez de reintentarse, porque no hay forma de recuperarlo.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "moderation.messaging-audit.listener-enabled", havingValue = "true")
public class ModerationMessageDeletedListener {

  static final String EVENT_TYPE = "moderation.message_deleted";

  private final ModerationAuditLoggerPort audit;
  private final ObjectMapper json;

  @RabbitListener(
      queues = "${moderation.messaging-audit.queue:server.moderation.message-deleted.v1}")
  public void onMessageDeleted(Message message) {
    audit.log(decode(message.getBody()));
  }

  ModerationAuditEntry decode(byte[] body) {
    try {
      JsonNode event = json.readTree(body);
      if (!EVENT_TYPE.equals(event.path("type").asString(""))) {
        throw new IllegalArgumentException("Unexpected event type");
      }
      UUID serverId = UUID.fromString(requiredText(event, "serverId"));
      UUID channelId = UUID.fromString(requiredText(event, "channelId"));
      UUID messageId = UUID.fromString(requiredText(event, "messageId"));
      String deletedBy = requiredText(event, "deletedBy");
      return ModerationAuditEntry.forMessageDeletion(
          serverId,
          deletedBy,
          ModerationAction.MESSAGE_DELETED,
          channelId,
          messageId,
          parseInstant(requiredText(event, "occurredAt")));
    } catch (RuntimeException failure) {
      log.warn("moderation_message_deleted_event_malformed", failure);
      throw new AmqpRejectAndDontRequeueException("Malformed message deletion event", failure);
    }
  }

  private static String requiredText(JsonNode event, String field) {
    String value = event.path(field).asString("");
    if (value.isBlank()) throw new IllegalArgumentException("Missing " + field);
    return value;
  }

  private static Instant parseInstant(String value) {
    try {
      return Instant.parse(value);
    } catch (DateTimeException e) {
      return OffsetDateTime.parse(value).toInstant();
    }
  }
}
