package com.discordia.user.adapter.out.messaging;

import com.discordia.user.application.model.AvatarPublication;
import com.discordia.user.application.port.out.AvatarMessagePublisher;
import com.discordia.user.configuration.secrets.AvatarConfigVault;
import com.discordia.user.domain.contract.AvatarContractVault;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/**
 * Espera confirm del broker fuera de la transacción de outbox; nunca registra payload ni errores
 * externos.
 */
@Component
@RequiredArgsConstructor
public final class RabbitAvatarMessagePublisher implements AvatarMessagePublisher {
  private final RabbitTemplate rabbit;
  private final AvatarConfigVault config;

  @Override
  public void publish(AvatarPublication publication) {
    var correlation = new CorrelationData(publication.eventId().toString());
    try {
      rabbit.convertAndSend(
          publication.exchange(),
          publication.routingKey(),
          publication.payload(),
          message -> {
            var properties = message.getMessageProperties();
            properties.setContentType(AvatarContractVault.JSON_CONTENT_TYPE);
            properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            properties.setMessageId(publication.eventId().toString());
            properties.setHeader(AvatarContractVault.EVENT_TYPE, publication.eventType());
            return message;
          },
          correlation);
      var confirm =
          correlation
              .getFuture()
              .get(config.outboxConfirmTimeout().toMillis(), TimeUnit.MILLISECONDS);
      if (!confirm.ack() || correlation.getReturned() != null)
        throw new IllegalStateException("Avatar publication was not routed and confirmed");
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Avatar publication interrupted", interrupted);
    } catch (Exception failure) {
      throw new IllegalStateException("Avatar publication failed", failure);
    }
  }
}
