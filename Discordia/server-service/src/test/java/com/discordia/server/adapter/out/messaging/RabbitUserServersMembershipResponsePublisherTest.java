package com.discordia.server.adapter.out.messaging;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.server.adapter.messaging.contract.ServerMembershipContract;
import com.discordia.server.adapter.messaging.contract.UserServersMembershipResponse;
import com.discordia.server.application.result.server.UserServersMembershipResult;
import com.discordia.server.configuration.ServerEventsProperties;
import com.discordia.server.domain.model.Username;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import tools.jackson.databind.json.JsonMapper;

class RabbitUserServersMembershipResponsePublisherTest {
  private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
  private final JsonMapper json = JsonMapper.builder().build();
  private final RabbitUserServersMembershipResponsePublisher publisher =
      new RabbitUserServersMembershipResponsePublisher(
          rabbit, json, new ServerEventsProperties("server.custom", null));

  @Test
  void publishesACompleteResponseUsingTheConfiguredExchange() {
    UUID correlationId = UUID.randomUUID();
    var result =
        new UserServersMembershipResult.Resolved(
            new Username("mateo"), List.of(UUID.randomUUID()), Map.of("notificationId", "test"));

    publisher.publish(correlationId, result);

    var captured = ArgumentCaptor.forClass(Message.class);
    verify(rabbit)
        .send(
            eq("server.custom"),
            eq(ServerMembershipContract.RESPONSE_ROUTING_KEY),
            captured.capture());
    var message = captured.getValue();
    var response = json.readValue(message.getBody(), UserServersMembershipResponse.class);
    assertThat(response.correlationId()).isEqualTo(correlationId);
    assertThat(response.payload().serverIds()).isEqualTo(result.serverIds());
    assertThat(response.payload().context()).isEqualTo(result.context());
    assertThat(message.getMessageProperties().getMessageId())
        .isEqualTo(response.eventId().toString());
    assertThat(message.getMessageProperties().getCorrelationId())
        .isEqualTo(correlationId.toString());
    assertThat(message.getMessageProperties().getDeliveryMode())
        .isEqualTo(MessageDeliveryMode.NON_PERSISTENT);
  }

  @Test
  void discardsAPublicationFailure() {
    doThrow(new IllegalStateException("unavailable"))
        .when(rabbit)
        .send(anyString(), anyString(), any(Message.class));
    assertThatCode(
            () ->
                publisher.publish(
                    UUID.randomUUID(),
                    new UserServersMembershipResult.Failed(new Username("mateo"), null)))
        .doesNotThrowAnyException();
  }
}
