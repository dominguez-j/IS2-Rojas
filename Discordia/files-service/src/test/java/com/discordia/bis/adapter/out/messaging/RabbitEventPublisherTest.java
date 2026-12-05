package com.discordia.bis.adapter.out.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import com.discordia.bis.adapter.exception.PublicationNotConfirmed;
import com.discordia.bis.application.model.valueObject.PendingEvent;
import com.discordia.bis.application.port.out.ContractVault;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

class RabbitEventPublisherTest {
  private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
  private final RabbitEventPublisher publisher =
      new RabbitEventPublisher(rabbit, Duration.ofMillis(10));
  private final PendingEvent event =
      new PendingEvent(
          UUID.randomUUID(),
          "AvatarValidationCompleted.v1",
          "avatar.events",
          "avatar.validated.v1",
          "{\"outcome\":\"APPROVED\"}");

  @Test
  void delaysCleanupSignalsWithTheStableUploadId() {
    var uploadId = UUID.randomUUID();
    doAnswer(
            invocation -> {
              assertThat((String) invocation.getArgument(0))
                  .isEqualTo(ContractVault.ATTACHMENT_CLEANUP_DELAYED_EXCHANGE);
              assertThat((String) invocation.getArgument(1))
                  .isEqualTo(ContractVault.ATTACHMENT_CLEANUP_WAKE_ROUTE);
              Message message = invocation.getArgument(2);
              assertThat(message.getMessageProperties().getMessageId())
                  .isEqualTo(uploadId.toString());
              assertThat((Integer) message.getMessageProperties().getHeader("x-delay"))
                  .isEqualTo(86_400_000);
              CorrelationData correlation = invocation.getArgument(3);
              correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
              return null;
            })
        .when(rabbit)
        .send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
    publisher.publish(uploadId, Duration.ofHours(24));
  }

  @Test
  void sendsPersistentJsonWithStableMessageIdentityAndRequiresConfirmation() {
    doAnswer(
            invocation -> {
              assertThat((String) invocation.getArgument(0)).isEqualTo(event.exchange());
              assertThat((String) invocation.getArgument(1)).isEqualTo(event.routingKey());
              Message message = invocation.getArgument(2);
              assertThat(message.getMessageProperties().getMessageId())
                  .isEqualTo(event.id().toString());
              assertThat(message.getMessageProperties().getDeliveryMode())
                  .isEqualTo(MessageDeliveryMode.PERSISTENT);
              assertThat(message.getMessageProperties().getContentType())
                  .isEqualTo("application/json");
              assertThat(message.getBody())
                  .isEqualTo(event.payload().getBytes(java.nio.charset.StandardCharsets.UTF_8));
              CorrelationData correlation = invocation.getArgument(3);
              correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
              return null;
            })
        .when(rabbit)
        .send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
    publisher.publish(event);
  }

  @Test
  void nackAndReturnedMessageAreNotSuccessfulPublications() {
    for (boolean nack : new boolean[] {true, false}) {
      doAnswer(
              invocation -> {
                CorrelationData correlation = invocation.getArgument(3);
                if (!nack) {
                  correlation.setReturned(
                      new ReturnedMessage(
                          invocation.getArgument(2),
                          312,
                          "NO_ROUTE",
                          event.exchange(),
                          event.routingKey()));
                }
                correlation.getFuture().complete(new CorrelationData.Confirm(!nack, null));
                return null;
              })
          .when(rabbit)
          .send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
      assertThatThrownBy(() -> publisher.publish(event))
          .isInstanceOfSatisfying(
              PublicationNotConfirmed.class,
              failure ->
                  assertThat(failure.getDiagnosticCode())
                      .isEqualTo(nack ? "BROKER_NACK" : "UNROUTABLE"));
    }
  }

  @Test
  void confirmationTimeoutAndInterruptRemainTechnicalFailures() {
    assertThatThrownBy(() -> publisher.publish(event))
        .isInstanceOfSatisfying(
            PublicationNotConfirmed.class,
            failure -> assertThat(failure.getDiagnosticCode()).isEqualTo("CONFIRMATION_TIMEOUT"));
    Thread.currentThread().interrupt();
    try {
      assertThatThrownBy(() -> publisher.publish(event))
          .isInstanceOfSatisfying(
              PublicationNotConfirmed.class,
              failure -> assertThat(failure.getDiagnosticCode()).isEqualTo("INTERRUPTED"));
      assertThat(Thread.currentThread().isInterrupted()).isTrue();
    } finally {
      Thread.interrupted();
    }
  }
}
