package com.discordia.voice.adapter.out.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.voice.domain.model.CallStatus;
import com.discordia.voice.domain.model.PrivateCall;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitOperations;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class RabbitVoiceEventsPublisherTest {

  private static final UUID CALL = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
  private static final UUID DM = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
  private static final UUID SERVER = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID LOBBY = UUID.fromString("00000000-0000-0000-0000-000000000002");

  private static final Instant NOW = Instant.parse("2026-11-16T22:00:00Z");

  private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
  private final ObjectMapper json = JsonMapper.builder().build();
  private final RabbitVoiceEventsPublisher publisher =
      new RabbitVoiceEventsPublisher(
          rabbit, json, new TopicExchange("voice.custom"), Clock.fixed(NOW, ZoneOffset.UTC), true);

  @Test
  void aCallUpdateCarriesOnlyTheCallAndItsParticipants() {
    publisher.callUpdated(call(CallStatus.ACTIVE));

    var message = ArgumentCaptor.forClass(Message.class);
    verify(rabbit).send(eq("voice.custom"), eq("voice.calls.call-updated.v1"), message.capture());
    JsonNode body = envelope(message.getValue(), "call-updated");
    assertThat(body.path("payload").path("callId").asText()).isEqualTo(CALL.toString());
    assertThat(body.path("payload").path("caller").asText()).isEqualTo("alice");
    assertThat(body.path("payload").path("callee").asText()).isEqualTo("bob");
    assertThat(body.path("payload").size()).isEqualTo(3);
  }

  @Test
  void aParticipantsChangeCarriesOnlyTheServerAndChannel() {
    publisher.participantsChanged(SERVER, LOBBY);

    var message = ArgumentCaptor.forClass(Message.class);
    verify(rabbit)
        .send(eq("voice.custom"), eq("voice.rooms.participants-changed.v1"), message.capture());
    JsonNode body = envelope(message.getValue(), "participants-changed");
    assertThat(body.path("payload").path("serverId").asText()).isEqualTo(SERVER.toString());
    assertThat(body.path("payload").path("channelId").asText()).isEqualTo(LOBBY.toString());
    assertThat(body.path("payload").size()).isEqualTo(2);
  }

  @Test
  void eachPublicationHasItsOwnEventId() {
    publisher.callUpdated(call(CallStatus.RINGING));
    publisher.callUpdated(call(CallStatus.ACTIVE));

    var message = ArgumentCaptor.forClass(Message.class);
    verify(rabbit, times(2)).send(anyString(), anyString(), message.capture());
    assertThat(message.getAllValues().get(0).getMessageProperties().getMessageId())
        .isNotEqualTo(message.getAllValues().get(1).getMessageProperties().getMessageId());
  }

  @Test
  void discardsBrokerFailures() {
    doThrow(new IllegalStateException("broker unavailable"))
        .when(rabbit)
        .send(anyString(), anyString(), any(Message.class));

    publisher.callUpdated(call(CallStatus.ENDED));
    publisher.participantsChanged(SERVER, LOBBY);

    verify(rabbit, times(2)).send(anyString(), anyString(), any(Message.class));
  }

  @Test
  void ringingPublishesPersistentPayloadWithStableIdAndRetriesLostConfirmation() {
    RabbitOperations operations = mock(RabbitOperations.class);
    when(rabbit.invoke(any()))
        .thenAnswer(
            invocation -> {
              RabbitOperations.OperationsCallback<?> callback = invocation.getArgument(0);
              return callback.doInRabbit(operations);
            });
    doThrow(new IllegalStateException("confirmation timeout"))
        .doNothing()
        .when(operations)
        .waitForConfirmsOrDie(500);

    publisher.callRinging(call(CallStatus.RINGING), NOW.plusSeconds(30));

    var messages = ArgumentCaptor.forClass(Message.class);
    verify(operations, times(2))
        .send(eq("voice.custom"), eq("voice.push.call-ringing.v1"), messages.capture());
    assertThat(messages.getAllValues())
        .allSatisfy(
            message -> {
              var properties = message.getMessageProperties();
              assertThat(properties.getMessageId()).isEqualTo(CALL.toString());
              assertThat(properties.getDeliveryMode()).isEqualTo(MessageDeliveryMode.PERSISTENT);
              assertThat(properties.getExpiration()).isEqualTo("30000");
              assertThat(json.readTree(message.getBody()))
                  .isEqualTo(
                      json.readTree(
                          """
          {"eventId":"%s","source":"voice","type":"call-ringing","version":1,
           "payload":{"callId":"%s","caller":"alice","recipient":"bob","video":false,
                      "occurredAt":"%s","expiresAt":"%s"}}
          """
                              .formatted(CALL, CALL, NOW, NOW.plusSeconds(30))));
            });
  }

  @Test
  void disabledOrExpiredRingingDoesNotReachTheBroker() {
    var disabled =
        new RabbitVoiceEventsPublisher(
            rabbit,
            json,
            new TopicExchange("voice.custom"),
            Clock.fixed(NOW, ZoneOffset.UTC),
            false);
    disabled.callRinging(call(CallStatus.RINGING), NOW.plusSeconds(30));
    publisher.callRinging(call(CallStatus.RINGING), NOW);
    verify(rabbit, never()).invoke(any());
  }

  @Test
  @EnabledIfEnvironmentVariable(named = "VOICE_TEST_AMQP_URL", matches = ".+")
  void ringingCanBeConfirmedAndReadFromARealBroker() throws Exception {
    var client = new com.rabbitmq.client.ConnectionFactory();
    client.setUri(System.getenv("VOICE_TEST_AMQP_URL"));
    var connection = new CachingConnectionFactory(client);
    connection.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.SIMPLE);
    var template = new RabbitTemplate(connection);
    var admin = new RabbitAdmin(template);
    String prefix = "test.voice." + UUID.randomUUID();
    var exchange = new TopicExchange(prefix, false, false);
    var queue = new Queue(prefix + ".push", false, false, false);
    try {
      admin.declareExchange(exchange);
      admin.declareQueue(queue);
      admin.declareBinding(
          BindingBuilder.bind(queue).to(exchange).with("voice.push.call-ringing.v1"));
      var real =
          new RabbitVoiceEventsPublisher(
              template, json, exchange, Clock.fixed(NOW, ZoneOffset.UTC), true);

      real.callRinging(call(CallStatus.RINGING), NOW.plusSeconds(30));

      Message message = template.receive(queue.getName(), 5000);
      assertThat(message).isNotNull();
      assertThat(message.getMessageProperties().getMessageId()).isEqualTo(CALL.toString());
      assertThat(json.readTree(message.getBody()).path("payload").path("recipient").asText())
          .isEqualTo("bob");
    } finally {
      try {
        admin.deleteQueue(queue.getName());
        admin.deleteExchange(exchange.getName());
      } finally {
        connection.destroy();
      }
    }
  }

  /** Comprueba el sobre común de ADR-015 y devuelve el cuerpo. */
  private JsonNode envelope(Message message, String type) {
    JsonNode body = json.readTree(message.getBody());
    var properties = message.getMessageProperties();
    assertThat(body.path("eventId").asText()).isEqualTo(properties.getMessageId());
    assertThat(body.path("source").asText()).isEqualTo("voice");
    assertThat(body.path("type").asText()).isEqualTo(type);
    assertThat(body.path("version").asInt()).isEqualTo(1);
    assertThat(properties.getContentType()).isEqualTo("application/json");
    assertThat(properties.getDeliveryMode()).isEqualTo(MessageDeliveryMode.NON_PERSISTENT);
    return body;
  }

  private static PrivateCall call(CallStatus status) {
    return new PrivateCall(CALL, DM, "alice", "bob", status, false, NOW);
  }
}
