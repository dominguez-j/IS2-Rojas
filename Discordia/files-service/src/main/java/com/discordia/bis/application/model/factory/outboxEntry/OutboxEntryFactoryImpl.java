package com.discordia.bis.application.model.factory.outboxEntry;

import com.discordia.bis.application.exception.InvalidValidationEvent;
import com.discordia.bis.application.model.valueObject.DeletionContract;
import com.discordia.bis.application.model.valueObject.OutboxEntry;
import com.discordia.bis.application.model.valueObject.OutboxState;
import com.discordia.bis.application.model.valueObject.ValidationContract;
import com.discordia.bis.application.port.out.ContractVault;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class OutboxEntryFactoryImpl implements OutboxEntryFactory {
  @Override
  public OutboxEntry createValidationResult(
      UUID eventId, String key, String type, String payload, Instant time) {
    var contract = ValidationContract.ofEventType(type).orElseThrow(InvalidValidationEvent::new);
    return pending(
        eventId, key, type, contract.getExchange(), contract.getRoutingKey(), payload, time);
  }

  @Override
  public OutboxEntry createDeletionResult(
      UUID eventId, String key, String payload, Instant time, DeletionContract contract) {
    return pending(
        eventId,
        key,
        contract.getCompletedEventType(),
        contract.getEventsExchange(),
        contract.getCompletedRoutingKey(),
        payload,
        time);
  }

  @Override
  public OutboxEntry createAttachmentConfirmation(UUID uploadId, String payload, Instant time) {
    return pending(
        uploadId,
        "attachment-confirmation:" + uploadId,
        ContractVault.ATTACHMENT_CONFIRMATION_EVENT,
        ContractVault.ATTACHMENT_CONFIRMATION_EXCHANGE,
        ContractVault.ATTACHMENT_CONFIRMATION_ROUTE,
        payload,
        time);
  }

  private static OutboxEntry pending(
      UUID eventId,
      String key,
      String type,
      String exchange,
      String route,
      String payload,
      Instant time) {
    return OutboxEntry.builder()
        .eventId(eventId)
        .resultKey(key)
        .eventType(type)
        .exchangeName(exchange)
        .routingKey(route)
        .payload(payload)
        .state(OutboxState.PENDING)
        .createdAt(time)
        .build();
  }
}
