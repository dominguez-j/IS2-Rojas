package com.discordia.gateway.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import tools.jackson.databind.ObjectMapper;

@Component
public class SessionRevocationPublisher {
  private static final Duration PUBLISH_TIMEOUT = Duration.ofSeconds(2);
  private static final Logger log = LoggerFactory.getLogger(SessionRevocationPublisher.class);

  private final RabbitTemplate rabbit;
  private final ObjectMapper json;
  private final Clock clock;
  private final String exchange;

  public SessionRevocationPublisher(
      RabbitTemplate rabbit,
      ObjectMapper json,
      Clock clock,
      FanoutExchange sessionRevokedExchange) {
    this.rabbit = rabbit;
    this.json = json;
    this.clock = clock;
    this.exchange = sessionRevokedExchange.getName();
  }

  public Mono<Void> publish(UUID sessionId) {
    return Mono.defer(
        () -> {
          var event = new SessionRevoked(UUID.randomUUID(), sessionId, clock.instant().toString());
          return publishEvent(event, event.event_id(), false);
        });
  }

  public Mono<Void> publishRecorded(UUID eventId, UUID sessionId, Instant occurredAt) {
    return Mono.defer(
        () ->
            publishEvent(
                new SessionRevoked(eventId, sessionId, occurredAt.toString()),
                UUID.randomUUID(),
                true));
  }

  private Mono<Void> publishEvent(SessionRevoked event, UUID attemptId, boolean confirmFromNs) {
    var eventId = event.event_id().toString();
    return Mono.fromCallable(() -> send(event, attemptId, confirmFromNs))
        .subscribeOn(Schedulers.boundedElastic())
        .flatMap(
            publication ->
                Mono.fromFuture(publication.getFuture(), true)
                    .flatMap(
                        confirm -> {
                          if (publication.getReturned() != null) {
                            return Mono.error(new PublicationFailure("UNROUTABLE"));
                          }
                          if (!confirm.isAck()) {
                            return Mono.error(new PublicationFailure("BROKER_NACK"));
                          }
                          return Mono.just(confirm);
                        }))
        .timeout(PUBLISH_TIMEOUT)
        .doOnSuccess(
            ignored ->
                log.atInfo()
                    .addKeyValue("event.action", "auth.session.revocation.published")
                    .addKeyValue("event.outcome", "success")
                    .addKeyValue("event_id", eventId)
                    .log("Session revocation publication confirmed by the broker"))
        .doOnError(
            error ->
                log.atError()
                    .addKeyValue("event.action", "auth.session.revocation.publish_failed")
                    .addKeyValue("event.outcome", "technical_failure")
                    .addKeyValue("event.reason", failureReason(error))
                    .addKeyValue("event_id", eventId)
                    .addKeyValue("error.type", error.getClass().getSimpleName())
                    .log("Session was revoked but its event could not be confirmed"))
        .then();
  }

  private String failureReason(Throwable error) {
    if (error instanceof PublicationFailure failure) {
      return failure.getMessage();
    }
    return error instanceof java.util.concurrent.TimeoutException
        ? "CONFIRMATION_TIMEOUT"
        : "PUBLICATION_FAILED";
  }

  private CorrelationData send(SessionRevoked event, UUID attemptId, boolean confirmFromNs) {
    var correlation = new CorrelationData(attemptId.toString());
    var builder =
        MessageBuilder.withBody(json.writeValueAsBytes(event))
            .setContentType(MessageProperties.CONTENT_TYPE_JSON)
            .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
            .setMessageId(event.event_id().toString());
    if (confirmFromNs) {
      builder.setHeader("x-discordia-ns-confirm", true);
    }
    rabbit.send(exchange, "", builder.build(), correlation);
    return correlation;
  }

  private static final class PublicationFailure extends RuntimeException {
    PublicationFailure(String reason) {
      super(reason);
    }
  }

  private record SessionRevoked(UUID event_id, UUID session_id, String occurred_at) {}
}
