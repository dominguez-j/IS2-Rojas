package com.discordia.gateway.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

class SessionRevocationPublisherTest {
  private static final String EXCHANGE = "auth.session.revoked.v1";
  private static final Instant NOW = Instant.parse("2026-11-12T14:00:00Z");
  private static final Duration TTL = Duration.ofMinutes(15);
  private final UUID sid = UUID.randomUUID();
  private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
  private final ObjectMapper json = new ObjectMapper();
  private final SessionRevocationPublisher publisher =
      new SessionRevocationPublisher(
          rabbit,
          json,
          Clock.fixed(NOW, ZoneOffset.UTC),
          new FanoutExchange(EXCHANGE, true, false));

  @Test
  void sendsAPersistentVersionedEventToTheFanoutExchange() {
    doAnswer(
            invocation -> {
              Message message = invocation.getArgument(2);
              CorrelationData confirmation = invocation.getArgument(3);
              var payload = json.readTree(message.getBody());
              assertThat(payload.get("session_id").asText()).isEqualTo(sid.toString());
              assertThat(payload.get("occurred_at").asText()).isEqualTo(NOW.toString());
              assertThat(payload.get("event_id").asText()).isEqualTo(confirmation.getId());
              assertThat(payload.size()).isEqualTo(3);
              assertThat(message.getMessageProperties().getHeaders())
                  .doesNotContainKey("x-discordia-ns-confirm");
              assertThat(message.getMessageProperties().getDeliveryMode())
                  .isEqualTo(MessageDeliveryMode.PERSISTENT);
              assertThat(message.getMessageProperties().getContentType())
                  .isEqualTo("application/json");
              confirmation.getFuture().complete(new CorrelationData.Confirm(true, null));
              return null;
            })
        .when(rabbit)
        .send(eq(EXCHANGE), eq(""), any(Message.class), any(CorrelationData.class));

    publisher.publish(sid).block(Duration.ofSeconds(5));
  }

  @Test
  void recordedRevocationKeepsMessageIdentityAcrossBrokerRetries() {
    UUID eventId = UUID.randomUUID();
    var attempts = new ArrayList<String>();
    doAnswer(
            invocation -> {
              Message message = invocation.getArgument(2);
              CorrelationData confirmation = invocation.getArgument(3);
              var payload = json.readTree(message.getBody());
              assertThat(message.getMessageProperties().getMessageId())
                  .isEqualTo(eventId.toString());
              assertThat(message.getMessageProperties().getHeaders())
                  .containsEntry("x-discordia-ns-confirm", true);
              assertThat(message.getMessageProperties().getDeliveryMode())
                  .isEqualTo(MessageDeliveryMode.PERSISTENT);
              assertThat(payload.get("event_id").asText()).isEqualTo(eventId.toString());
              assertThat(payload.get("session_id").asText()).isEqualTo(sid.toString());
              assertThat(payload.get("occurred_at").asText()).isEqualTo(NOW.toString());
              attempts.add(confirmation.getId());
              confirmation
                  .getFuture()
                  .complete(new CorrelationData.Confirm(attempts.size() > 1, null));
              return null;
            })
        .when(rabbit)
        .send(eq(EXCHANGE), eq(""), any(Message.class), any(CorrelationData.class));

    assertThatThrownBy(
            () -> publisher.publishRecorded(eventId, sid, NOW).block(Duration.ofSeconds(5)))
        .hasMessage("BROKER_NACK");
    publisher.publishRecorded(eventId, sid, NOW).block(Duration.ofSeconds(5));
    assertThat(attempts).hasSize(2).doesNotHaveDuplicates();
  }

  @Test
  void brokerNackDoesNotUndoSuccessfulRevocation() {
    doAnswer(
            invocation -> {
              CorrelationData confirmation = invocation.getArgument(3);
              confirmation
                  .getFuture()
                  .complete(new CorrelationData.Confirm(false, "broker rejected"));
              return null;
            })
        .when(rabbit)
        .send(eq(EXCHANGE), eq(""), any(Message.class), any(CorrelationData.class));

    revocationWithRedisResult(true).revoke(sid).block(Duration.ofSeconds(5));
  }

  @Test
  void redisFailureDoesNotPublishARevocation() {
    assertThatThrownBy(
            () -> revocationWithRedisResult(false).revoke(sid).block(Duration.ofSeconds(5)))
        .isInstanceOf(RefreshTokenStoreUnavailableException.class);
    verifyNoInteractions(rabbit);
  }

  @Test
  @EnabledIfEnvironmentVariable(named = "NS_TEST_LAVINMQ_URL", matches = ".+")
  void lavinMqCopiesThePublishedEventToIndependentSubscriberQueues() {
    var connection = new CachingConnectionFactory(URI.create(System.getenv("NS_TEST_LAVINMQ_URL")));
    connection.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED);
    connection.setPublisherReturns(true);
    var admin = new RabbitAdmin(connection);
    var client = new RabbitTemplate(connection);
    client.setMandatory(true);
    var exchange =
        new FanoutExchange("test.auth.session.revoked." + UUID.randomUUID(), true, false);
    var first = new Queue(exchange.getName() + ".first");
    var second = new Queue(exchange.getName() + ".second");

    try {
      admin.declareExchange(exchange);
      admin.declareQueue(first);
      admin.declareQueue(second);
      admin.declareBinding(BindingBuilder.bind(first).to(exchange));
      admin.declareBinding(BindingBuilder.bind(second).to(exchange));

      new SessionRevocationPublisher(client, json, Clock.fixed(NOW, ZoneOffset.UTC), exchange)
          .publish(sid)
          .block(Duration.ofSeconds(5));

      var firstCopy = client.receive(first.getName(), 5_000);
      var secondCopy = client.receive(second.getName(), 5_000);
      assertThat(firstCopy).isNotNull();
      assertThat(secondCopy).isNotNull();
      assertThat(json.readTree(firstCopy.getBody()).get("session_id").asText())
          .isEqualTo(sid.toString());
      assertThat(secondCopy.getBody()).isEqualTo(firstCopy.getBody());
    } finally {
      try {
        admin.deleteQueue(first.getName());
        admin.deleteQueue(second.getName());
        admin.deleteExchange(exchange.getName());
      } finally {
        connection.destroy();
      }
    }
  }

  @SuppressWarnings("unchecked")
  private SessionRevocationService revocationWithRedisResult(boolean stored) {
    var redis = mock(ReactiveStringRedisTemplate.class);
    var values = (ReactiveValueOperations<String, String>) mock(ReactiveValueOperations.class);
    when(redis.opsForValue()).thenReturn(values);
    when(values.set("auth:revoked-session:" + sid, "revoked", TTL)).thenReturn(Mono.just(stored));
    return new SessionRevocationService(redis, TTL, publisher);
  }
}
