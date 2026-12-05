package com.discordia.bis.application.service;

import com.discordia.bis.application.port.in.ImageValidationApplicationService;
import com.discordia.bis.application.result.PollingRegistrationResult;
import com.discordia.bis.application.result.ValidationAdmissionResult;
import com.discordia.bis.application.result.ValidationResult;
import com.discordia.bis.application.usecase.validation.admitValidation.AdmitValidationUseCase;
import com.discordia.bis.application.usecase.validation.dispatchValidation.ValidationTaskDispatch;
import com.discordia.bis.application.usecase.validation.recordMalformedEvent.RecordMalformedEventUseCase;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImageUseCase;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Fachada del flujo completo; únicamente delega en sus casos de uso. */
@Service
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
@RequiredArgsConstructor
public final class ImageValidationApplicationServiceImpl
    implements ImageValidationApplicationService {
  private final ValidateImageUseCase validateImageUseCase;
  private final RecordMalformedEventUseCase recordMalformedEventUseCase;
  private final AdmitValidationUseCase admission;

  private final Optional<ValidationTaskDispatch> dispatch;

  @Override
  public void wakeValidation(UUID taskId) {
    dispatch.orElseThrow().getWake().handle(taskId);
  }

  @Override
  public void executeValidation(UUID taskId) {
    dispatch.orElseThrow().getExecution().handle(taskId);
  }

  @Override
  public PollingRegistrationResult startValidationRecovery() {
    return new PollingRegistrationResult(dispatch.orElseThrow().getRecovery().handle());
  }

  @Override
  public ValidationAdmissionResult admit(ValidateImage request) {
    return admission.handle(request);
  }

  @Override
  public ValidationResult validate(ValidateImage validationRequest) {
    return validateImageUseCase.handle(validationRequest);
  }

  @Override
  public void recordMalformed(String pubSubMessageId, String payloadFingerprint) {
    recordMalformedEventUseCase.handle(pubSubMessageId, payloadFingerprint);
  }
}
