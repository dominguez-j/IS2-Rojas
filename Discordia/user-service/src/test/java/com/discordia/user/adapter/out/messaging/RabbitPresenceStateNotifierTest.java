package com.discordia.user.adapter.out.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.discordia.user.domain.model.valueObject.UserProfileState;
import com.discordia.user.domain.model.valueObject.Username;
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

class RabbitPresenceStateNotifierTest {
  private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
  private final ObjectMapper json = new ObjectMapper();
  private final RabbitPresenceStateNotifier notifier =
      new RabbitPresenceStateNotifier(rabbit, json, new TopicExchange("users.custom"));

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
    notifier.notifyAfterCommit(new Username("Mateo"), UserProfileState.DO_NOT_DISTURB);
    verifyNoInteractions(rabbit);

    TransactionSynchronizationUtils.triggerAfterCommit();

    var message = ArgumentCaptor.forClass(Message.class);
    verify(rabbit)
        .send(eq("users.custom"), eq("users.presence.state-changed.v1"), message.capture());
    var body = json.readTree(message.getValue().getBody());
    var properties = message.getValue().getMessageProperties();
    assertThat(body.path("eventId").asText()).isEqualTo(properties.getMessageId());
    assertThat(body.path("source").asText()).isEqualTo("users");
    assertThat(body.path("type").asText()).isEqualTo("state-changed");
    assertThat(body.path("version").asInt()).isEqualTo(1);
    assertThat(body.path("payload").path("username").asText()).isEqualTo("mateo");
    assertThat(body.path("payload").path("state").asText()).isEqualTo("DO_NOT_DISTURB");
    assertThat(body.path("payload").size()).isEqualTo(2);
    assertThat(properties.getDeliveryMode()).isEqualTo(MessageDeliveryMode.NON_PERSISTENT);
  }

  @Test
  void doesNotPublishOnRollbackAndDiscardsBrokerFailures() {
    notifier.notifyAfterCommit(new Username("mateo"), UserProfileState.IDLE);
    TransactionSynchronizationUtils.triggerAfterCompletion(
        TransactionSynchronization.STATUS_ROLLED_BACK);
    verifyNoInteractions(rabbit);

    TransactionSynchronizationManager.clearSynchronization();
    TransactionSynchronizationManager.initSynchronization();
    doThrow(new IllegalStateException("broker unavailable"))
        .when(rabbit)
        .send(anyString(), anyString(), any(Message.class));
    notifier.notifyAfterCommit(new Username("mateo"), UserProfileState.IDLE);
    TransactionSynchronizationUtils.triggerAfterCommit();
    verify(rabbit).send(anyString(), anyString(), any(Message.class));
  }
}
