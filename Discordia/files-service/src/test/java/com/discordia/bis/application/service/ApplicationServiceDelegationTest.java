package com.discordia.bis.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.discordia.bis.application.command.deletion.claimDeletionTasks.ClaimDeletionTasks;
import com.discordia.bis.application.model.valueObject.DeletionRequest;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.model.valueObject.ValidationProgress;
import com.discordia.bis.application.result.DeletionAdmissionResult;
import com.discordia.bis.application.result.DeletionResult;
import com.discordia.bis.application.result.PublicationResult;
import com.discordia.bis.application.result.TaskClaimsResult;
import com.discordia.bis.application.result.ValidationResult;
import com.discordia.bis.application.usecase.deletion.admitDeletion.AdmitDeletionUseCase;
import com.discordia.bis.application.usecase.deletion.claimDeletionTasks.ClaimDeletionTasksUseCase;
import com.discordia.bis.application.usecase.deletion.executeDeletion.ExecuteDeletionUseCase;
import com.discordia.bis.application.usecase.deletion.recoverDeletions.RecoverDeletionsUseCase;
import com.discordia.bis.application.usecase.outbox.claimPublicationTasks.ClaimPublicationTasksUseCase;
import com.discordia.bis.application.usecase.outbox.publishPendingEvent.PublishPendingEventUseCase;
import com.discordia.bis.application.usecase.validation.admitValidation.AdmitValidationUseCase;
import com.discordia.bis.application.usecase.validation.recordMalformedEvent.RecordMalformedEventUseCase;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImageUseCase;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ApplicationServiceDelegationTest {
  @Test
  void validationFacadeDelegatesBothOperationsWithoutChangingInputsOrResults() {
    var validateImage = mock(ValidateImageUseCase.class);
    var recordMalformed = mock(RecordMalformedEventUseCase.class);
    var validationRequest = mock(ValidateImage.class);
    var validationResult = new ValidationResult(ValidationProgress.RETRY);
    when(validateImage.handle(validationRequest)).thenReturn(validationResult);
    var facade =
        new ImageValidationApplicationServiceImpl(
            validateImage, recordMalformed, mock(AdmitValidationUseCase.class), Optional.empty());

    assertThat(facade.validate(validationRequest)).isSameAs(validationResult);
    facade.recordMalformed("message-id", "fingerprint");

    verify(validateImage).handle(validationRequest);
    verify(recordMalformed).handle("message-id", "fingerprint");
    verifyNoMoreInteractions(validateImage, recordMalformed);
  }

  @Test
  void deletionFacadeDelegatesAllOperationsWithoutAddingWorkflowDecisions() {
    var admitDeletion = mock(AdmitDeletionUseCase.class);
    var claimTasks = mock(ClaimDeletionTasksUseCase.class);
    var executeDeletion = mock(ExecuteDeletionUseCase.class);
    var recoverDeletions = mock(RecoverDeletionsUseCase.class);
    var deletionRequest = mock(DeletionRequest.class);
    var taskClaim = mock(TaskClaim.class);
    var leaseDuration = Duration.ofMinutes(2);
    var admissionResult = new DeletionAdmissionResult(false);
    var taskClaims = new TaskClaimsResult(List.of(taskClaim));
    when(admitDeletion.handle(deletionRequest)).thenReturn(admissionResult);
    when(claimTasks.handle(new ClaimDeletionTasks(2, "worker-owner", leaseDuration)))
        .thenReturn(taskClaims);
    when(executeDeletion.handle(taskClaim)).thenReturn(DeletionResult.STALE);
    when(recoverDeletions.handle(100)).thenReturn(3);
    var facade =
        new ImageDeletionApplicationServiceImpl(
            admitDeletion,
            claimTasks,
            executeDeletion,
            recoverDeletions,
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty());

    assertThat(facade.admit(deletionRequest)).isSameAs(admissionResult);
    assertThat(facade.claimAvailable(new ClaimDeletionTasks(2, "worker-owner", leaseDuration)))
        .isSameAs(taskClaims);
    assertThat(facade.delete(taskClaim)).isEqualTo(DeletionResult.STALE);
    assertThat(facade.recover(100)).isEqualTo(3);

    verify(admitDeletion).handle(deletionRequest);
    verify(claimTasks).handle(new ClaimDeletionTasks(2, "worker-owner", leaseDuration));
    verify(executeDeletion).handle(taskClaim);
    verify(recoverDeletions).handle(100);
    verifyNoMoreInteractions(admitDeletion, claimTasks, executeDeletion, recoverDeletions);
  }

  @Test
  void publicationFacadeDelegatesClaimAndPublicationWithoutCallingTheBroker() {
    var claimTasks = mock(ClaimPublicationTasksUseCase.class);
    var publishEvent = mock(PublishPendingEventUseCase.class);
    var leaseDuration = Duration.ofMinutes(2);
    var taskClaim = mock(TaskClaim.class);
    var taskClaims = new TaskClaimsResult(List.of(taskClaim));
    var publicationResult = new PublicationResult(false);
    when(claimTasks.handle(2, "worker-owner", leaseDuration)).thenReturn(taskClaims);
    when(publishEvent.handle(taskClaim)).thenReturn(publicationResult);
    var facade =
        new OutboxPublicationApplicationServiceImpl(claimTasks, publishEvent, Optional.empty());

    assertThat(facade.claimAvailable(2, "worker-owner", leaseDuration)).isSameAs(taskClaims);
    assertThat(facade.publish(taskClaim)).isSameAs(publicationResult);

    verify(claimTasks).handle(2, "worker-owner", leaseDuration);
    verify(publishEvent).handle(taskClaim);
    verifyNoMoreInteractions(claimTasks, publishEvent);
  }
}
