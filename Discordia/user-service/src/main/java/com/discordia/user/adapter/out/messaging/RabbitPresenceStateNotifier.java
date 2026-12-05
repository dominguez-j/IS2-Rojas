package com.discordia.user.adapter.out.messaging;

import com.discordia.user.application.port.out.PresenceStateNotifier;
import com.discordia.user.domain.model.valueObject.UserProfileState;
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

/**
 * Publica {@code users.presence.state-changed.v1} en modalidad best-effort, como el aviso de
 * miniatura: si se pierde, Messaging sigue mostrando el estado anterior hasta el próximo cambio o
 * hasta que el usuario se reconecte.
 */
@Component
public final class RabbitPresenceStateNotifier implements PresenceStateNotifier {
  private static final Logger LOG = LoggerFactory.getLogger(RabbitPresenceStateNotifier.class);

  private final RabbitTemplate rabbit;
  private final ObjectMapper json;
  private final TopicExchange exchange;

  public RabbitPresenceStateNotifier(
      RabbitTemplate rabbit,
      ObjectMapper json,
      @Qualifier("userEventsExchange") TopicExchange exchange) {
    this.rabbit = rabbit;
    this.json = json;
    this.exchange = exchange;
  }

  @Override
  public void notifyAfterCommit(Username owner, UserProfileState state) {
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            publish(owner, state);
          }
        });
  }

  private void publish(Username owner, UserProfileState state) {
    var eventId = UUID.randomUUID();
    try {
      var event =
          new StateChanged(
              eventId, "users", "state-changed", 1, new Payload(owner.value(), state.name()));
      var message =
          MessageBuilder.withBody(json.writeValueAsBytes(event))
              .setContentType(MessageProperties.CONTENT_TYPE_JSON)
              .setDeliveryMode(MessageDeliveryMode.NON_PERSISTENT)
              .setMessageId(eventId.toString())
              .build();
      rabbit.send(exchange.getName(), UserRealtimeRoutingKeys.presenceStateChanged(), message);
    } catch (RuntimeException failure) {
      LOG.warn("Discarding failed presence state publication eventId={}", eventId);
    }
  }

  private record StateChanged(
      UUID eventId, String source, String type, int version, Payload payload) {}

  private record Payload(String username, String state) {}
}
