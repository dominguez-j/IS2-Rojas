package com.discordia.bis.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.discordia.bis.application.command.validation.recordPromotion.RecordPromotion;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.result.*;
import com.discordia.bis.application.usecase.validation.admitValidation.AdmitValidationUseCase;
import com.discordia.bis.application.usecase.validation.beginPromotion.BeginPromotionUseCase;
import com.discordia.bis.application.usecase.validation.completeValidation.CompleteValidationUseCase;
import com.discordia.bis.application.usecase.validation.finalizeValidation.FinalizeValidationUseCaseImpl;
import com.discordia.bis.application.usecase.validation.prepareValidation.PrepareValidationUseCase;
import com.discordia.bis.application.usecase.validation.recordMalformedEvent.RecordMalformedEventUseCase;
import com.discordia.bis.application.usecase.validation.recordPromotion.RecordPromotionUseCase;
import com.discordia.bis.application.usecase.validation.recordValidationFailure.RecordValidationFailureUseCase;
import com.discordia.bis.application.usecase.validation.validateImage.*;
import com.discordia.bis.domain.model.*;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.discordia.bis.support.TestVaults;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class ImageValidationApplicationServiceTest {
  private final PrepareValidationUseCase prepare = mock(PrepareValidationUseCase.class);
  private final BeginPromotionUseCase begin = mock(BeginPromotionUseCase.class);
  private final RecordPromotionUseCase copied = mock(RecordPromotionUseCase.class);
  private final RecordValidationFailureUseCase failed = mock(RecordValidationFailureUseCase.class);
  private final CompleteValidationUseCase complete = mock(CompleteValidationUseCase.class);
  private final RecordMalformedEventUseCase malformed = mock(RecordMalformedEventUseCase.class);
  private final ImageStorage storage = mock(ImageStorage.class);
  private final ImageInspector inspector = mock(ImageInspector.class);
  private final WorkflowLog log = mock(WorkflowLog.class);
  private final UUID upload = UUID.randomUUID();
  private final ValidateImage request =
      new ValidateImage(
          new ImageUpload(upload, new ObjectVersion("pending-bucket", "pending/" + upload, 1)),
          Instant.now(),
          "google-1");
  private final ImageValidationApplicationServiceImpl service =
      new ImageValidationApplicationServiceImpl(
          new ValidateImageUseCaseImpl(
              prepare,
              begin,
              copied,
              failed,
              new FinalizeValidationUseCaseImpl(complete, log),
              storage,
              inspector,
              TestVaults.config("pending-bucket", "validated-bucket"),
              log),
          malformed,
          mock(AdmitValidationUseCase.class),
          Optional.empty());

  @Test
  void approvedImageIsPromotedAndItsGenerationRecordedBeforeConsolidating() {
    when(prepare.handle(any())).thenReturn(new ValidationResult(ValidationProgress.PROCESS));
    var source = new SourceImage(1, new byte[] {1});
    var result = ImageValidation.approved(UploadKind.AVATAR, "image/png", 1);
    var id = UUID.randomUUID();
    var destination = new ObjectVersion("validated-bucket", "avatars/" + upload, 2);
    when(storage.read(any())).thenReturn(source);
    when(inspector.inspect(source, UploadKind.AVATAR)).thenReturn(result);
    when(begin.handle(any())).thenReturn(new PromotionResult(Optional.of(id)));
    when(storage.promote(request.upload(), "validated-bucket", result)).thenReturn(destination);
    when(complete.handle(any())).thenReturn(new MutationResult(true));
    assertThat(service.validate(request).isTerminal()).isTrue();
    var order = inOrder(prepare, storage, copied, complete, log);
    order.verify(prepare).handle(any());
    order.verify(log).validationStarted(request);
    order.verify(storage).read(request.upload().source());
    order.verify(log).promotionStarted(request, id);
    order.verify(storage).promote(request.upload(), "validated-bucket", result);
    order.verify(copied).handle(new RecordPromotion(id, destination));
    order.verify(log).promotionRecorded(request, id);
    order.verify(complete).handle(any());
    order.verify(log).validationCompleted(request, result);
  }

  @Test
  void deniedPromotionWithNonterminalProgressRequestsRetryWithoutCopying() {
    when(prepare.handle(any()))
        .thenReturn(
            new ValidationResult(ValidationProgress.PROCESS),
            new ValidationResult(ValidationProgress.RETRY));
    when(storage.read(any())).thenReturn(new SourceImage(1, new byte[] {1}));
    when(inspector.inspect(any(), any()))
        .thenReturn(ImageValidation.approved(UploadKind.AVATAR, "image/png", 1));
    when(begin.handle(any())).thenReturn(new PromotionResult(Optional.empty()));
    assertThat(service.validate(request).progress()).isEqualTo(ValidationProgress.RETRY);
    verify(storage, never()).promote(any(), any(), any());
    verifyNoInteractions(complete);
  }

  @Test
  void malformedDeliveryIsRecordedWithoutReadingAnImage() {
    service.recordMalformed("pubsub-message", "payload-fingerprint");
    verify(malformed).handle("pubsub-message", "payload-fingerprint");
    verifyNoInteractions(storage, inspector, log);
  }

  @Test
  void completedDuplicateNeverReadsOrPromotesAnImage() {
    when(prepare.handle(any())).thenReturn(new ValidationResult(ValidationProgress.TERMINAL));
    assertThat(service.validate(request).isTerminal()).isTrue();
    verifyNoInteractions(storage, inspector, complete);
  }

  @Test
  void rejectedContentIsConsolidatedWithoutPromotion() {
    when(prepare.handle(any())).thenReturn(new ValidationResult(ValidationProgress.PROCESS));
    when(storage.read(any())).thenReturn(new SourceImage(3, new byte[] {1, 2, 3}));
    var rejected = ImageValidation.rejected("INVALID_IMAGE_FORMAT", 3);
    when(inspector.inspect(any(), any())).thenReturn(rejected);
    when(complete.handle(any())).thenReturn(new MutationResult(true));
    assertThat(service.validate(request).isTerminal()).isTrue();
    verifyNoInteractions(begin, copied);
    verify(log).validationCompleted(request, rejected);
  }

  @Test
  void cancellationBeforeCopyPreventsPromotionAndApproval() {
    when(prepare.handle(any()))
        .thenReturn(
            new ValidationResult(ValidationProgress.PROCESS),
            new ValidationResult(ValidationProgress.TERMINAL));
    when(storage.read(any())).thenReturn(new SourceImage(1, new byte[] {1}));
    when(inspector.inspect(any(), any()))
        .thenReturn(ImageValidation.approved(UploadKind.AVATAR, "image/png", 1));
    when(begin.handle(any())).thenReturn(new PromotionResult(Optional.empty()));
    assertThat(service.validate(request).isTerminal()).isTrue();
    verifyNoInteractions(complete, copied);
    verify(storage, never()).promote(any(), any(), any());
  }

  @Test
  void technicalReadFailureIsRetriedWithoutInventingARejection() {
    when(prepare.handle(any())).thenReturn(new ValidationResult(ValidationProgress.PROCESS));
    var problem = new IllegalStateException("safe-test-failure");
    when(storage.read(any())).thenThrow(problem);
    when(failed.handle(any()))
        .thenReturn(new ValidationFailureResult(ValidationProgress.RETRY, true, false));
    assertThat(service.validate(request).progress()).isEqualTo(ValidationProgress.RETRY);
    verifyNoInteractions(complete);
    verify(log).validationFailed(request, problem, false);
  }
}
