package com.discordia.user.adapter.out.messaging;

import com.discordia.user.application.port.out.ThumbnailRefreshNotifier;
import com.discordia.user.domain.model.valueObject.Username;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

@Component
public final class RabbitThumbnailRefreshNotifier implements ThumbnailRefreshNotifier {
  private static final Logger LOG = LoggerFactory.getLogger(RabbitThumbnailRefreshNotifier.class);

  private final RabbitTemplate rabbit;
  private final ObjectMapper json;
  private final TopicExchange exchange;

  public RabbitThumbnailRefreshNotifier(
      RabbitTemplate rabbit,
      ObjectMapper json,
      @Qualifier("userEventsExchange") TopicExchange exchange) {
    this.rabbit = rabbit;
    this.json = json;
    this.exchange = exchange;
  }

  @Override
  public void notifyAfterCommit(Username owner, UUID uploadId) {
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            publish(owner, uploadId);
          }
        });
  }

  private void publish(Username owner, UUID uploadId) {
    var eventId = UUID.randomUUID();
    try {
      var event =
          new ThumbnailUpdated(
              eventId, "users", "thumbnail-updated", 1, new Payload(owner.value(), uploadId));
      var message =
          MessageBuilder.withBody(json.writeValueAsBytes(event))
              .setContentType(MessageProperties.CONTENT_TYPE_JSON)
              .setDeliveryMode(MessageDeliveryMode.NON_PERSISTENT)
              .setMessageId(eventId.toString())
              .build();
      rabbit.send(exchange.getName(), UserRealtimeRoutingKeys.thumbnailUpdated(), message);
    } catch (RuntimeException failure) {
      LOG.warn("Discarding failed thumbnail refresh publication eventId={}", eventId);
    }
  }

  private record ThumbnailUpdated(
      UUID eventId, String source, String type, int version, Payload payload) {}

  private record Payload(String username, UUID uploadId) {}
}
