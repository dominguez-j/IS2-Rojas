package com.discordia.bis.application.usecase.validation.validateImage;

import com.discordia.bis.application.command.validation.beginPromotion.BeginPromotion;
import com.discordia.bis.application.command.validation.completeValidation.CompleteValidation;
import com.discordia.bis.application.command.validation.prepareValidation.PrepareValidation;
import com.discordia.bis.application.command.validation.recordPromotion.RecordPromotion;
import com.discordia.bis.application.command.validation.recordValidationFailure.RecordValidationFailure;
import com.discordia.bis.application.model.valueObject.ValidationProgress;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.ImageInspector;
import com.discordia.bis.application.port.out.ImageStorage;
import com.discordia.bis.application.port.out.WorkflowLog;
import com.discordia.bis.application.result.ValidationResult;
import com.discordia.bis.application.usecase.validation.beginPromotion.BeginPromotionUseCase;
import com.discordia.bis.application.usecase.validation.finalizeValidation.FinalizeValidationUseCase;
import com.discordia.bis.application.usecase.validation.prepareValidation.PrepareValidationUseCase;
import com.discordia.bis.application.usecase.validation.recordPromotion.RecordPromotionUseCase;
import com.discordia.bis.application.usecase.validation.recordValidationFailure.RecordValidationFailureUseCase;
import com.discordia.bis.domain.model.ImageValidation;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Ejecuta una validación reclamada en el worker invocador; GCS queda fuera de transacciones. */
@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class ValidateImageUseCaseImpl implements ValidateImageUseCase {
  private final PrepareValidationUseCase prepareValidationHandler;
  private final BeginPromotionUseCase beginPromotionHandler;
  private final RecordPromotionUseCase recordPromotionHandler;
  private final RecordValidationFailureUseCase recordValidationFailureHandler;
  private final FinalizeValidationUseCase finalizeValidationUseCase;
  private final ImageStorage imageStorage;
  private final ImageInspector imageInspector;
  private final ConfigVault configVault;
  private final WorkflowLog workflowLog;

  @Override
  public ValidationResult handle(ValidateImage validationRequest) {
    var validationPreparation =
        prepareValidationHandler.handle(new PrepareValidation(validationRequest));
    if (validationPreparation.progress() != ValidationProgress.PROCESS)
      return validationPreparation;
    try {
      workflowLog.validationStarted(validationRequest);
      var imageValidationResult =
          imageInspector.inspect(
              imageStorage.read(validationRequest.upload().source()),
              validationRequest.upload().kind());
      var promotedObjectVersion =
          imageValidationResult.isApproved()
              ? promoteApprovedImageAndRecordGeneration(validationRequest, imageValidationResult)
              : Optional.<ObjectVersion>empty();
      if (imageValidationResult.isApproved() && promotedObjectVersion.isEmpty()) {
        var currentValidationProgress =
            prepareValidationHandler.handle(new PrepareValidation(validationRequest));
        return currentValidationProgress.isTerminal()
            ? currentValidationProgress
            : new ValidationResult(ValidationProgress.RETRY);
      }
      var completed =
          finalizeValidationUseCase.handle(
              new CompleteValidation(
                  validationRequest, imageValidationResult, promotedObjectVersion));
      return completed.applied()
          ? new ValidationResult(ValidationProgress.TERMINAL)
          : prepareValidationHandler.handle(new PrepareValidation(validationRequest));
    } catch (RuntimeException technicalFailure) {
      var recordedFailure =
          recordValidationFailureHandler.handle(new RecordValidationFailure(validationRequest));
      if (recordedFailure.recorded())
        workflowLog.validationFailed(
            validationRequest, technicalFailure, recordedFailure.exhausted());
      return new ValidationResult(recordedFailure.progress());
    }
  }

  /**
   * Invoca al imageStorage para hacer la promoción y la registra en la base de datos. Devuelve
   * Optional.empty() en los casos en los que no puede llevarse a cabo la promoción, que están
   * listados en BeginPromotionUseCase.handle; en caso contrario, realiza la promoción y devuelve la
   * versión del objeto promovido.
   */
  private Optional<ObjectVersion> promoteApprovedImageAndRecordGeneration(
      ValidateImage validationRequest, ImageValidation imageValidationResult) {
    return beginPromotionHandler
        .handle(new BeginPromotion(validationRequest, configVault.validatedBucket()))
        .promotionId()
        .map(
            promotionId -> {
              workflowLog.promotionStarted(validationRequest, promotionId);
              var promotedObjectVersion =
                  imageStorage.promote(
                      validationRequest.upload(),
                      configVault.validatedBucket(),
                      imageValidationResult);
              validationRequest
                  .upload()
                  .requireDestination(promotedObjectVersion, configVault.validatedBucket());
              recordPromotionHandler.handle(
                  new RecordPromotion(promotionId, promotedObjectVersion));
              workflowLog.promotionRecorded(validationRequest, promotionId);
              return promotedObjectVersion;
            });
  }
}
