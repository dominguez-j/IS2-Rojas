package com.discordia.bis.application.usecase.outbox.publishPendingEvent;

import com.discordia.bis.application.command.outbox.confirmPublication.ConfirmPublication;
import com.discordia.bis.application.command.outbox.recordPublicationFailure.RecordPublicationFailure;
import com.discordia.bis.application.command.outbox.recordPublicationFailure.RecordPublicationFailureHandler;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.EventPublisher;
import com.discordia.bis.application.port.out.WorkflowLog;
import com.discordia.bis.application.query.outbox.findPendingEvent.FindPendingEvent;
import com.discordia.bis.application.query.outbox.findPendingEvent.FindPendingEventHandler;
import com.discordia.bis.application.result.PublicationResult;
import com.discordia.bis.application.usecase.outbox.confirmPublication.ConfirmPublicationUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

/**
 * Publica un evento outbox y confirma su estado durable después del publisher confirm. Las llamadas
 * externas quedan fuera de transacciones de base.
 */
@RequiredArgsConstructor
@Component
@ConditionalOnExpression(ConfigVault.OUTBOX_FLOWS)
public final class PublishPendingEventUseCaseImpl implements PublishPendingEventUseCase {
  private final FindPendingEventHandler findPendingEventHandler;
  private final EventPublisher eventPublisher;
  private final ConfirmPublicationUseCase confirmPublicationUseCase;
  private final RecordPublicationFailureHandler recordPublicationFailureHandler;
  private final WorkflowLog workflowLog;

  @Override
  public PublicationResult handle(TaskClaim publicationTaskClaim) {
    try {
      var pendingEvent =
          findPendingEventHandler.handle(new FindPendingEvent(publicationTaskClaim)).event();
      pendingEvent.ifPresent(eventPublisher::publish);
      return new PublicationResult(
          confirmPublicationUseCase
              .handle(new ConfirmPublication(publicationTaskClaim), pendingEvent)
              .applied());
    } catch (RuntimeException technicalFailure) {
      var recordedFailure =
          recordPublicationFailureHandler.handle(
              new RecordPublicationFailure(publicationTaskClaim));
      if (recordedFailure.recorded())
        workflowLog.publicationFailed(
            publicationTaskClaim, technicalFailure, recordedFailure.exhausted());
      return new PublicationResult(false, recordedFailure.retryDelay());
    }
  }
}
