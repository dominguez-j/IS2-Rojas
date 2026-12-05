package com.discordia.bis.application.usecase.validation.completeValidation;

import com.discordia.bis.application.command.validation.completeValidation.CompleteValidation;
import com.discordia.bis.application.command.validation.completeValidationReceipt.CompleteValidationReceipt;
import com.discordia.bis.application.command.validation.completeValidationReceipt.CompleteValidationReceiptHandler;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.ValidationProgress;
import com.discordia.bis.application.port.out.PromotionRepository;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.port.out.TransactionManager;
import com.discordia.bis.application.result.MutationResult;
import com.discordia.bis.application.usecase.thumbnail.admitThumbnail.AdmitThumbnailUseCase;
import com.discordia.bis.application.usecase.validation.publishValidationResult.PublishValidationResultUseCase;
import com.discordia.bis.application.usecase.validation.resolveValidationState.ResolveValidationStateUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Consolida el primer resultado terminal con inbox, outbox y tarea en una transacción, sin GCS ni
 * broker.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class CompleteValidationUseCaseImpl implements CompleteValidationUseCase {
  private final TransactionManager transactions;
  private final ResolveValidationStateUseCase state;
  private final PromotionRepository promotions;
  private final PublishValidationResultUseCase publish;
  private final CompleteValidationReceiptHandler complete;
  private final TaskRepository tasks;
  private final AdmitThumbnailUseCase thumbnails;

  @Override
  public MutationResult handle(CompleteValidation input) {
    return transactions.transact(
        () -> {
          if (state.handle(input.validation()).progress() != ValidationProgress.PROCESS)
            return new MutationResult(false);
          var claim = input.validation().claim().orElseThrow();
          if (!tasks.markTaskCompleted(claim.taskId(), claim.token()))
            return new MutationResult(false);
          if (input.result().isApproved()) requireRecordedCopy(input);
          var publication = publish.handle(input);
          complete.handle(new CompleteValidationReceipt(input.validation(), publication.payload()));
          thumbnails.handle(input);
          return new MutationResult(true);
        });
  }

  private void requireRecordedCopy(CompleteValidation input) {
    var destination = input.destination().orElseThrow(MessageConflict::new);
    if (!destination.object().equals(input.validation().upload().destinationObject())
        || !promotions.hasRecordedCopy(input.validation().upload().id(), destination))
      throw new MessageConflict();
  }
}
