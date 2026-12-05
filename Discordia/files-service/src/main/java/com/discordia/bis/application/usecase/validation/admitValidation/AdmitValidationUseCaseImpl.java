package com.discordia.bis.application.usecase.validation.admitValidation;

import com.discordia.bis.application.command.validation.lockValidationUpload.LockValidationUploadHandler;
import com.discordia.bis.application.model.factory.validationInbox.ValidationInboxFactory;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.query.validation.findValidationProgress.FindValidationProgressHandler;
import com.discordia.bis.application.result.ValidationAdmissionResult;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Admite inbox y tarea juntos antes del ACK, sin acceder a GCS. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class AdmitValidationUseCaseImpl implements AdmitValidationUseCase {
  private final TransactionManager transactions;
  private final LockValidationUploadHandler lock;
  private final FindValidationProgressHandler progressQuery;
  private final ValidationInboxFactory factory;
  private final InboxRepository inbox;
  private final TaskRepository tasks;
  private final ValidationTaskCodec codec;
  private final TimeProvider clock;

  @Override
  public ValidationAdmissionResult handle(ValidateImage input) {

    return transactions.transact(
        () -> {
          lock.handle(input);
          var progress = progressQuery.handle(input);
          if (progress.isTerminal()) return new ValidationAdmissionResult(false);
          var previous = inbox.getByKey(input.operationKey());
          var receipt =
              previous.orElseGet(
                  () ->
                      factory.create(input, clock.now()).toBuilder()
                          .state(InboxState.ADMITTED)
                          .build());
          if (previous.isEmpty()) inbox.save(receipt);
          boolean created =
              tasks.enqueueTask(
                  input.operationKey(),
                  TaskKind.VALIDATE_IMAGE,
                  codec.encode(
                      new ValidateImage(input.upload(), input.uploadedAt(), receipt.eventId())),
                  receipt.recordedAt(),
                  receipt.technicalFailures(),
                  receipt.nextAttemptAt() == null ? receipt.recordedAt() : receipt.nextAttemptAt());
          return new ValidationAdmissionResult(created);
        });
  }
}
