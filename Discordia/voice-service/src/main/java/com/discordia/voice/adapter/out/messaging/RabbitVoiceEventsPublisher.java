package com.discordia.voice.adapter.out.messaging;

import com.discordia.voice.application.port.out.PrivateCallEventsPort;
import com.discordia.voice.application.port.out.VoiceRoomEventsPort;
import com.discordia.voice.domain.model.PrivateCall;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * Avisos de voice para messaging-service (ADR-015 de messaging), en el exchange topic de voice. El
 * sobre es {@code eventId, source, type, version, payload} y la clave {@code
 * voice.<grupo>.<tipo>.v<versión>}:
 *
 * <ul>
 *   <li>{@code voice.calls.call-updated.v1}: cambió una llamada privada. Messaging avisa a los dos
 *       participantes.
 *   <li>{@code voice.rooms.participants-changed.v1}: alguien entró o salió de un canal de voz.
 *       Messaging avisa a quienes miran ese servidor.
 * </ul>
 *
 * <p>El evento de inicio de timbrado para NS tiene una ruta separada y se publica de forma
 * persistente. Los avisos para Messaging no llevan estado (el cliente lo consulta a voice-service),
 * no se persisten y un fallo del broker solo se registra.
 */
public final class RabbitVoiceEventsPublisher
    implements PrivateCallEventsPort, VoiceRoomEventsPort {

  static final String SOURCE = "voice";
  static final int VERSION = 1;
  static final String CALL_UPDATED = "call-updated";
  static final String CALL_UPDATED_KEY = routingKey("calls", CALL_UPDATED);
  static final String CALL_RINGING = "call-ringing";
  static final String CALL_RINGING_KEY = routingKey("push", CALL_RINGING);
  private static final int RINGING_PUBLISH_ATTEMPTS = 2;
  private static final long CONFIRM_TIMEOUT_MS = 500;
  static final String PARTICIPANTS_CHANGED = "participants-changed";
  static final String PARTICIPANTS_CHANGED_KEY = routingKey("rooms", PARTICIPANTS_CHANGED);

  private static final Logger LOG = LoggerFactory.getLogger(RabbitVoiceEventsPublisher.class);

  private final RabbitTemplate rabbit;
  private final ObjectMapper json;
  private final TopicExchange exchange;
  private final Clock clock;
  private final boolean incomingPushEnabled;

  public RabbitVoiceEventsPublisher(
      RabbitTemplate rabbit,
      ObjectMapper json,
      TopicExchange exchange,
      Clock clock,
      boolean incomingPushEnabled) {
    this.rabbit = rabbit;
    this.json = json;
    this.exchange = exchange;
    this.clock = clock;
    this.incomingPushEnabled = incomingPushEnabled;
  }

  @Override
  public void callUpdated(PrivateCall call) {
    publish(
        CALL_UPDATED_KEY,
        CALL_UPDATED,
        new CallPayload(call.callId(), call.caller(), call.callee()));
  }

  @Override
  public void callRinging(PrivateCall call, Instant expiresAt) {
    if (!incomingPushEnabled) {
      return;
    }
    var payload =
        new RingingPayload(
            call.callId(),
            call.caller(),
            call.callee(),
            call.video(),
            call.createdAt().toString(),
            expiresAt.toString());
    for (int attempt = 1; attempt <= RINGING_PUBLISH_ATTEMPTS; attempt++) {
      long ttl = Duration.between(clock.instant(), expiresAt).toMillis();
      if (ttl <= 0) {
        return;
      }
      try {
        var event = new Envelope(call.callId(), SOURCE, CALL_RINGING, VERSION, payload);
        var message =
            MessageBuilder.withBody(json.writeValueAsBytes(event))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .setMessageId(call.callId().toString())
                .setExpiration(Long.toString(ttl))
                .build();
        rabbit.invoke(
            operations -> {
              operations.send(exchange.getName(), CALL_RINGING_KEY, message);
              operations.waitForConfirmsOrDie(Math.min(ttl, CONFIRM_TIMEOUT_MS));
              return null;
            });
        return;
      } catch (RuntimeException failure) {
        if (attempt == RINGING_PUBLISH_ATTEMPTS) {
          LOG.warn("Call push event was not confirmed callId={}", call.callId());
        }
      }
    }
  }

  @Override
  public void participantsChanged(UUID serverId, UUID channelId) {
    publish(PARTICIPANTS_CHANGED_KEY, PARTICIPANTS_CHANGED, new RoomPayload(serverId, channelId));
  }

  private void publish(String routingKey, String type, Object payload) {
    UUID eventId = UUID.randomUUID();
    try {
      var event = new Envelope(eventId, SOURCE, type, VERSION, payload);
      var message =
          MessageBuilder.withBody(json.writeValueAsBytes(event))
              .setContentType(MessageProperties.CONTENT_TYPE_JSON)
              .setDeliveryMode(MessageDeliveryMode.NON_PERSISTENT)
              .setMessageId(eventId.toString())
              .build();
      rabbit.send(exchange.getName(), routingKey, message);
    } catch (RuntimeException failure) {
      LOG.warn("Discarding failed voice event publication eventId={} type={}", eventId, type);
    }
  }

  private static String routingKey(String group, String type) {
    return SOURCE + "." + group + "." + type + ".v" + VERSION;
  }

  private record Envelope(UUID eventId, String source, String type, int version, Object payload) {}

  /** Solo identifica la llamada y a quién avisar. */
  private record CallPayload(UUID callId, String caller, String callee) {}

  private record RingingPayload(
      UUID callId,
      String caller,
      String recipient,
      boolean video,
      String occurredAt,
      String expiresAt) {}

  /** Solo identifica el canal: los participantes se consultan a voice-service. */
  private record RoomPayload(UUID serverId, UUID channelId) {}
}
