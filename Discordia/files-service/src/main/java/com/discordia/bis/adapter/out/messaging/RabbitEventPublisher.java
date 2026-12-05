package com.discordia.bis.adapter.out.messaging;

import com.discordia.bis.adapter.exception.PublicationNotConfirmed;
import com.discordia.bis.application.model.MessageUploadReservation;
import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.model.valueObject.PendingEvent;
import com.discordia.bis.application.port.out.AttachmentCleanupSignalPublisher;
import com.discordia.bis.application.port.out.BrokerTaskSignalPublisher;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.port.out.EventPublisher;
import com.discordia.bis.application.port.out.LinkedAttachmentDeletionRepository;
import jakarta.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@RequiredArgsConstructor
@Component
@ConditionalOnExpression(
    ConfigVault.OUTBOX_FLOWS + " || ${bis.message-upload.cleanup.enabled:false}")
public final class RabbitEventPublisher
    implements EventPublisher, AttachmentCleanupSignalPublisher, BrokerTaskSignalPublisher {
  private final RabbitTemplate rabbit;
  private final Duration confirmTimeout;
  private final JsonMapper json = JsonMapper.builder().build();

  @Autowired
  public RabbitEventPublisher(RabbitTemplate rabbit, ConfigVault config) {
    this(rabbit, config.confirmTimeout());
  }

  @PostConstruct
  void enableMandatoryRouting() {
    rabbit.setMandatory(true);
  }

  @Override
  public void publish(PendingEvent event) {
    publish(event, Duration.ZERO);
  }

  @Override
  public void publishTaskSignal(BrokerTaskFlow flow, UUID taskId, Duration delay) {
    String route =
        switch (flow) {
          case AVATAR_DELETE -> ContractVault.AVATAR_DELETE_WORK_ROUTE;
          case EMOJI_DELETE -> ContractVault.EMOJI_DELETE_WORK_ROUTE;
          case SERVER_ICON_DELETE -> ContractVault.SERVER_ICON_DELETE_WORK_ROUTE;
          case RECONCILE -> ContractVault.RECONCILE_WORK_ROUTE;
          case VALIDATE_IMAGE -> ContractVault.VALIDATION_WORK_ROUTE;
          case GENERATE_THUMBNAIL -> ContractVault.THUMBNAIL_WORK_ROUTE;
        };
    String exchange =
        switch (flow) {
          case AVATAR_DELETE -> ContractVault.AVATAR_DELETE_WORK_EXCHANGE;
          case EMOJI_DELETE -> ContractVault.EMOJI_DELETE_WORK_EXCHANGE;
          case SERVER_ICON_DELETE -> ContractVault.SERVER_ICON_DELETE_WORK_EXCHANGE;
          case RECONCILE -> ContractVault.RECONCILE_WORK_EXCHANGE;
          case VALIDATE_IMAGE -> ContractVault.VALIDATION_WORK_EXCHANGE;
          case GENERATE_THUMBNAIL -> ContractVault.THUMBNAIL_WORK_EXCHANGE;
        };
    publish(
        new PendingEvent(taskId, route, exchange, route, "{\"task_id\":\"" + taskId + "\"}"),
        delay);
  }

  @Override
  public void publish(UUID uploadId, Duration delay) {
    var event =
        new PendingEvent(
            uploadId,
            ContractVault.ATTACHMENT_CLEANUP_WAKE_ROUTE,
            ContractVault.ATTACHMENT_CLEANUP_DELAYED_EXCHANGE,
            ContractVault.ATTACHMENT_CLEANUP_WAKE_ROUTE,
            "{\"upload_id\":\"" + uploadId + "\"}");
    publish(event, delay);
  }

  @Override
  public void requestClosure(MessageUploadReservation reservation, Instant eligibleAt) {
    var destination = reservation.destination();
    publish(
        new PendingEvent(
            reservation.uploadId(),
            ContractVault.ATTACHMENT_CLEANUP_CLOSE_ROUTE,
            ContractVault.ATTACHMENT_CLEANUP_EXCHANGE,
            ContractVault.ATTACHMENT_CLEANUP_CLOSE_ROUTE,
            json.writeValueAsString(
                Map.of(
                    "upload_id",
                    reservation.uploadId(),
                    "actor_id",
                    reservation.actorId(),
                    "scope_id",
                    destination.scopeId(),
                    "scope_type",
                    destination.serverId().isPresent() ? "channel" : "dm",
                    "eligible_at",
                    eligibleAt.toString()))));
  }

  @Override
  public void publishLinkedDeletionResult(LinkedAttachmentDeletionRepository.Record result) {
    var command = result.command();
    publish(
        new PendingEvent(
            command.deletionId(),
            ContractVault.LINKED_ATTACHMENT_DELETION_RESULT,
            ContractVault.LINKED_ATTACHMENT_DELETION_EXCHANGE,
            ContractVault.LINKED_ATTACHMENT_DELETION_RESULT,
            json.writeValueAsString(
                Map.of(
                    "deletion_id",
                    command.deletionId(),
                    "upload_id",
                    command.uploadId(),
                    "result",
                    result.result().orElseThrow()))));
  }

  private void publish(PendingEvent event, Duration delay) {
    var properties = new MessageProperties();
    properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
    properties.setContentEncoding(StandardCharsets.UTF_8.name());
    properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
    properties.setMessageId(event.id().toString());
    properties.setType(event.type());
    if (!delay.isZero()) {
      properties.setHeader("x-delay", Math.toIntExact(Math.ceilDiv(delay.toNanos(), 1_000_000L)));
    }
    var correlation = new CorrelationData(UUID.randomUUID().toString());
    rabbit.send(
        event.exchange(),
        event.routingKey(),
        new Message(event.payload().getBytes(StandardCharsets.UTF_8), properties),
        correlation);
    try {
      var confirmation =
          correlation.getFuture().get(confirmTimeout.toMillis(), TimeUnit.MILLISECONDS);
      if (!confirmation.ack()) throw new PublicationNotConfirmed("BROKER_NACK", null);
      if (correlation.getReturned() != null) throw new PublicationNotConfirmed("UNROUTABLE", null);
    } catch (InterruptedException failure) {
      Thread.currentThread().interrupt();
      throw new PublicationNotConfirmed("INTERRUPTED", failure);
    } catch (ExecutionException | TimeoutException failure) {
      throw new PublicationNotConfirmed(
          failure instanceof TimeoutException ? "CONFIRMATION_TIMEOUT" : "CONFIRMATION_FAILED",
          failure);
    }
  }
}
