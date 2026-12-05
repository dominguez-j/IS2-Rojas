package com.discordia.server.adapter.out.messaging;

import com.discordia.server.adapter.messaging.contract.ServerMembershipContract;
import com.discordia.server.adapter.messaging.contract.UserServersMembershipResponse;
import com.discordia.server.application.port.out.UserServersMembershipResponsePublisher;
import com.discordia.server.application.result.server.UserServersMembershipResult;
import com.discordia.server.configuration.ServerEventsProperties;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public final class RabbitUserServersMembershipResponsePublisher
    implements UserServersMembershipResponsePublisher {
  private static final Logger LOG =
      LoggerFactory.getLogger(RabbitUserServersMembershipResponsePublisher.class);
  private final RabbitTemplate rabbit;
  private final ObjectMapper json;
  private final ServerEventsProperties events;

  @Override
  public void publish(UUID correlationId, UserServersMembershipResult result) {
    UUID eventId = UUID.randomUUID();
    try {
      var response = UserServersMembershipResponse.fromResult(eventId, correlationId, result);
      var message =
          MessageBuilder.withBody(json.writeValueAsBytes(response))
              .setContentType(MessageProperties.CONTENT_TYPE_JSON)
              .setMessageId(eventId.toString())
              .setCorrelationId(correlationId.toString())
              .setDeliveryMode(MessageDeliveryMode.NON_PERSISTENT)
              .build();
      rabbit.send(events.exchange(), ServerMembershipContract.RESPONSE_ROUTING_KEY, message);
    } catch (RuntimeException failure) {
      LOG.warn(
          "Discarding failed user servers membership response eventId={} requestId={}",
          eventId,
          correlationId);
    }
  }
}
