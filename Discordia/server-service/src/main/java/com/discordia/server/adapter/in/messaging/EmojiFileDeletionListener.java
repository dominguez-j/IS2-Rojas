package com.discordia.server.adapter.in.messaging;

import com.discordia.server.application.command.emoji.ConfirmEmojiFileDeletionCommand;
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
 * Consume {@code EmojiObjectsDeletionCompleted.v1} de BIS. Un mensaje malformado, o que no
 * corresponde a ninguna baja pedida, va a la DLQ; una falla técnica se reintenta, porque no se
 * confirma hasta que la baja quedó registrada como terminada.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "emojis.deletion.listener-enabled", havingValue = "true")
public class EmojiFileDeletionListener {

  static final String EVENT_TYPE = "EmojiObjectsDeletionCompleted.v1";

  private final ServerEmojiApplicationService emojis;
  private final ObjectMapper json;

  @RabbitListener(queues = "${emojis.deletion.queue:server.emoji.deleted.v1}")
  public void onDeletionCompleted(Message message) {
    var command = decode(message.getBody());
    try {
      emojis.confirmFileDeletion(command);
    } catch (IllegalArgumentException unknown) {
      log.warn("emoji_file_deletion_confirmation_unknown deletionId={}", command.deletionId());
      throw new AmqpRejectAndDontRequeueException("Unknown emoji file deletion", unknown);
    }
  }

  ConfirmEmojiFileDeletionCommand decode(byte[] body) {
    try {
      JsonNode event = json.readTree(body);
      if (!EVENT_TYPE.equals(event.path("event_type").asString(""))
          || !"COMPLETED".equals(event.path("outcome").asString(""))
          || !event.path("request_no").canConvertToLong()) {
        throw new IllegalArgumentException("Unexpected deletion result");
      }
      return new ConfirmEmojiFileDeletionCommand(
          UUID.fromString(event.path("deletion_id").asString()),
          UUID.fromString(event.path("upload_id").asString()),
          event.path("request_no").asLong());
    } catch (RuntimeException failure) {
      log.warn("emoji_file_deletion_event_malformed");
      throw new AmqpRejectAndDontRequeueException("Malformed emoji deletion event", failure);
    }
  }
}
