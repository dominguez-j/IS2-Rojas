package com.discordia.server.adapter.in.messaging;

import com.discordia.server.application.command.icon.ConfirmServerIconFileDeletionCommand;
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
 * Consume {@code ServerIconObjectsDeletionCompleted.v1} de BIS. Un mensaje malformado, o que no
 * corresponde a ninguna baja pedida, va a la DLQ; una falla técnica se reintenta.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "server-icons.messaging.listener-enabled", havingValue = "true")
public class ServerIconFileDeletionListener {

  static final String EVENT_TYPE = "ServerIconObjectsDeletionCompleted.v1";

  private final ServerIconApplicationService icons;
  private final ObjectMapper json;

  @RabbitListener(queues = "${server-icons.messaging.deletion-queue:server.server-icon.deleted.v1}")
  public void onDeletionCompleted(Message message) {
    var command = decode(message.getBody());
    try {
      icons.confirmFileDeletion(command);
    } catch (IllegalArgumentException unknown) {
      log.warn(
          "server_icon_file_deletion_confirmation_unknown deletionId={}", command.deletionId());
      throw new AmqpRejectAndDontRequeueException("Unknown server icon file deletion", unknown);
    }
  }

  ConfirmServerIconFileDeletionCommand decode(byte[] body) {
    try {
      JsonNode event = json.readTree(body);
      if (!EVENT_TYPE.equals(event.path("event_type").asString(""))
          || !"COMPLETED".equals(event.path("outcome").asString(""))
          || !event.path("request_no").canConvertToLong()) {
        throw new IllegalArgumentException("Unexpected deletion result");
      }
      return new ConfirmServerIconFileDeletionCommand(
          UUID.fromString(event.path("deletion_id").asString()),
          UUID.fromString(event.path("upload_id").asString()),
          event.path("request_no").asLong());
    } catch (RuntimeException failure) {
      log.warn("server_icon_file_deletion_event_malformed");
      throw new AmqpRejectAndDontRequeueException("Malformed server icon deletion event", failure);
    }
  }
}
