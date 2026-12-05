package com.discordia.bis.application.usecase.validation.publishValidationResult;

import com.discordia.bis.application.command.validation.completeValidation.CompleteValidation;
import com.discordia.bis.application.factory.validation.ValidationEventFactory;
import com.discordia.bis.application.model.factory.outboxEntry.OutboxEntryFactory;
import com.discordia.bis.application.model.valueObject.TaskKind;
import com.discordia.bis.application.port.out.OutboxRepository;
import com.discordia.bis.application.port.out.PayloadService;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.port.out.TimeProvider;
import com.discordia.bis.application.port.out.ValidationEventEncoder;
import com.discordia.bis.application.result.ValidationPublicationResult;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Construye y registra evento outbox y tarea de publicación; participa en el commit del resultado.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class PublishValidationResultUseCaseImpl implements PublishValidationResultUseCase {
  private final ValidationEventFactory events;
  private final ValidationEventEncoder encoder;
  private final OutboxEntryFactory factory;
  private final OutboxRepository outbox;
  private final TaskRepository tasks;
  private final PayloadService payloads;
  private final TimeProvider clock;

  @Override
  public ValidationPublicationResult handle(CompleteValidation input) {
    var now = clock.now();
    var event = events.create(input.validation(), input.result(), input.destination(), now);
    var payload = encoder.encode(event);
    outbox.save(
        factory.createValidationResult(
            event.eventId(), input.validation().operationKey(), event.eventType(), payload, now));
    tasks.enqueueTask(
        "outbox:" + event.eventId(),
        TaskKind.PUBLISH_OUTBOX,
        payloads.buildPayloadFromUuid("event_id", event.eventId()),
        now);
    return new ValidationPublicationResult(payload);
  }
}
