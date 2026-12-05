package com.discordia.user.adapter.out.messaging;

import com.discordia.user.adapter.out.persistence.outbox.OutboxEventEntity;
import com.discordia.user.adapter.out.persistence.outbox.OutboxEventRepository;
import com.discordia.user.configuration.secrets.RabbitSecretVault;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OutboxPublisher {
  private final OutboxEventRepository repository;
  private final RabbitTemplate rabbitTemplate;

  private final RabbitSecretVault secrets;

  @Scheduled(fixedDelayString = "#{@rabbitSecretVault.outboxPollIntervalMs()}")
  public void publishPending() {
    repository
        .findByPublishedAtIsNullOrderByCreatedAtAsc(PageRequest.of(0, 50))
        .forEach(this::publish);
  }

  private void publish(OutboxEventEntity event) {
    CorrelationData correlation = new CorrelationData(event.getEventId().toString());
    try {
      rabbitTemplate.convertAndSend(
          event.getExchangeName() == null ? secrets.outboxExchange() : event.getExchangeName(),
          event.getRoutingKey(),
          event.getPayload(),
          message -> {
            message.getMessageProperties().setContentType("application/json");
            message.getMessageProperties().setMessageId(event.getEventId().toString());
            message.getMessageProperties().setHeader("event_type", event.getEventType());
            return message;
          },
          correlation);
      CorrelationData.Confirm confirm = correlation.getFuture().get(5, TimeUnit.SECONDS);
      if (!confirm.ack() || correlation.getReturned() != null) {
        throw new IllegalStateException(confirm.reason());
      }
      event.setPublishedAt(Instant.now());
      event.setLastError(null);
    } catch (Exception exception) {
      event.setAttempts(event.getAttempts() + 1);
      String message = exception.getMessage();
      event.setLastError(
          message == null ? exception.getClass().getSimpleName() : truncate(message));
    }
    repository.save(event);
  }

  private String truncate(String value) {
    return value.length() <= 500 ? value : value.substring(0, 500);
  }
}
