package com.discordia.user.adapter.out.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.discordia.user.domain.model.valueObject.Username;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronizationUtils;
import tools.jackson.databind.ObjectMapper;

class RabbitThumbnailRefreshNotifierTest {
  private static final UUID UPLOAD_ID = UUID.fromString("9c7a6b5d-4936-4a28-9e39-0519a6d2b42a");
  private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
  private final ObjectMapper json = new ObjectMapper();
  private final RabbitThumbnailRefreshNotifier notifier =
      new RabbitThumbnailRefreshNotifier(rabbit, json, new TopicExchange("users.custom"));

  @BeforeEach
  void startSynchronization() {
    TransactionSynchronizationManager.initSynchronization();
  }

  @AfterEach
  void clearSynchronization() {
    TransactionSynchronizationManager.clearSynchronization();
  }

  @Test
  void publishesOnlyAfterCommitUsingTheMessagingContract() {
    notifier.notifyAfterCommit(new Username("Mateo"), UPLOAD_ID);
    verifyNoInteractions(rabbit);

    TransactionSynchronizationUtils.triggerAfterCommit();

    var message = ArgumentCaptor.forClass(Message.class);
    verify(rabbit)
        .send(eq("users.custom"), eq("users.profile.thumbnail-updated.v1"), message.capture());
    var body = json.readTree(message.getValue().getBody());
    var properties = message.getValue().getMessageProperties();
    assertThat(body.path("eventId").asText()).isEqualTo(properties.getMessageId());
    assertThat(body.path("source").asText()).isEqualTo("users");
    assertThat(body.path("type").asText()).isEqualTo("thumbnail-updated");
    assertThat(body.path("version").asInt()).isEqualTo(1);
    assertThat(body.path("payload").path("username").asText()).isEqualTo("mateo");
    assertThat(body.path("payload").path("uploadId").asText()).isEqualTo(UPLOAD_ID.toString());
    assertThat(body.path("payload").size()).isEqualTo(2);
    assertThat(properties.getContentType()).isEqualTo("application/json");
    assertThat(properties.getDeliveryMode()).isEqualTo(MessageDeliveryMode.NON_PERSISTENT);
  }

  @Test
  void doesNotPublishOnRollback() {
    notifier.notifyAfterCommit(new Username("mateo"), UPLOAD_ID);
    TransactionSynchronizationUtils.triggerAfterCompletion(
        TransactionSynchronization.STATUS_ROLLED_BACK);
    verifyNoInteractions(rabbit);
  }

  @Test
  void discardsBrokerFailureAfterCommit() {
    doThrow(new IllegalStateException("broker unavailable"))
        .when(rabbit)
        .send(anyString(), anyString(), any(Message.class));
    notifier.notifyAfterCommit(new Username("mateo"), UPLOAD_ID);

    TransactionSynchronizationUtils.triggerAfterCommit();

    verify(rabbit).send(anyString(), anyString(), any(Message.class));
  }
}
