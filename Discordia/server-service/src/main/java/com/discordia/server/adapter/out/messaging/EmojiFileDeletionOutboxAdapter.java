package com.discordia.server.adapter.out.messaging;

import com.discordia.server.adapter.out.persistence.outbox.OutboxEventEntity;
import com.discordia.server.adapter.out.persistence.outbox.OutboxEventRepository;
import com.discordia.server.application.port.out.EmojiFileDeletionRequestPort;
import com.discordia.server.configuration.EmojiDeletionProperties;
import com.discordia.server.domain.model.EmojiFileDeletion;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Solicitud {@code EmojiObjectsDeletionRequested.v1} para BIS. Su decoder exige exactamente estos
 * siete campos: uno de más o de menos manda el mensaje a la DLQ. Cada pedido lleva un {@code
 * event_id} nuevo; la identidad estable de la baja es {@code deletion_id}.
 */
@Component
@RequiredArgsConstructor
public final class EmojiFileDeletionOutboxAdapter implements EmojiFileDeletionRequestPort {
  static final String EVENT_TYPE = "EmojiObjectsDeletionRequested.v1";

  private final OutboxEventRepository outbox;
  private final ObjectMapper json;
  private final Clock clock;
  private final EmojiDeletionProperties properties;

  @Override
  public void request(EmojiFileDeletion deletion) {
    UUID eventId = UUID.randomUUID();
    var body = new LinkedHashMap<String, Object>();
    body.put("event_id", eventId.toString());
    body.put("event_type", EVENT_TYPE);
    body.put("deletion_id", deletion.deletionId().toString());
    body.put("request_no", deletion.requestNo());
    body.put("upload_id", deletion.emojiId().toString());
    body.put("reason", deletion.reason());
    body.put("not_before", deletion.notBefore().toString());
    OutboxEventEntity event =
        new OutboxEventEntity(
            eventId,
            EVENT_TYPE,
            properties.routingKey(),
            json.writeValueAsString(body),
            clock.instant(),
            null,
            0,
            null);
    event.setExchangeName(properties.commandsExchange());
    outbox.save(event);
  }
}
