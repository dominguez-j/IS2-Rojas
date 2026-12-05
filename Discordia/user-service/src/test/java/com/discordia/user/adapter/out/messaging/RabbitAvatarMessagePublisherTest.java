package com.discordia.user.adapter.out.messaging;

import static com.discordia.user.AvatarVaultTestFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.model.AvatarPublication;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

class RabbitAvatarMessagePublisherTest {
  private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
  private final RabbitAvatarMessagePublisher publisher =
      new RabbitAvatarMessagePublisher(rabbit, avatarVault());
  private final AvatarPublication publication =
      new AvatarPublication(
          UUID.randomUUID(),
          UUID.randomUUID(),
          "AvatarObjectsDeletionRequested.v3",
          "avatar.commands",
          "avatar.delete.v3",
          "{}",
          0);

  private void respond(boolean acknowledged, boolean returned) {
    doAnswer(
            invocation -> {
              MessagePostProcessor processor = invocation.getArgument(3);
              var message =
                  processor.postProcessMessage(new Message(new byte[0], new MessageProperties()));
              assertThat(message.getMessageProperties().getDeliveryMode())
                  .isEqualTo(MessageDeliveryMode.PERSISTENT);
              assertThat(message.getMessageProperties().getMessageId())
                  .isEqualTo(publication.eventId().toString());
              assertThat(message.getMessageProperties().getContentType())
                  .isEqualTo("application/json");
              CorrelationData correlation = invocation.getArgument(4);
              if (returned)
                correlation.setReturned(
                    new ReturnedMessage(
                        message, 312, "NO_ROUTE", "avatar.commands", "avatar.delete.v3"));
              correlation.getFuture().complete(new CorrelationData.Confirm(acknowledged, null));
              return null;
            })
        .when(rabbit)
        .convertAndSend(
            anyString(),
            anyString(),
            any(Object.class),
            any(MessagePostProcessor.class),
            any(CorrelationData.class));
  }

  @Test
  void waitsForConfirmAndUsesPersistentStableIdentity() {
    respond(true, false);
    publisher.publish(publication);
    verify(rabbit)
        .convertAndSend(
            eq(publication.exchange()),
            eq(publication.routingKey()),
            eq("{}"),
            any(MessagePostProcessor.class),
            any(CorrelationData.class));
  }

  @Test
  void nackIsRetryableInsteadOfSuccess() {
    respond(false, false);
    assertThatThrownBy(() -> publisher.publish(publication))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void returnedMessageIsRetryableEvenAfterAck() {
    respond(true, true);
    assertThatThrownBy(() -> publisher.publish(publication))
        .isInstanceOf(IllegalStateException.class);
  }
}
