package com.discordia.bis.adapter.service;

import com.discordia.bis.application.port.in.ImageValidationApplicationService;
import com.discordia.bis.application.result.PollingRegistrationResult;
import com.discordia.bis.application.result.ValidationAdmissionResult;
import com.discordia.bis.application.result.ValidationResult;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@RequiredArgsConstructor
@Service
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class ImageValidationAdapterServiceImpl implements ImageValidationAdapterService {
  private final ImageValidationApplicationService application;

  @Override
  public void wakeValidation(UUID taskId) {
    application.wakeValidation(taskId);
  }

  @Override
  public void executeValidation(UUID taskId) {
    application.executeValidation(taskId);
  }

  @Override
  public PollingRegistrationResult startValidationRecovery() {
    return application.startValidationRecovery();
  }

  @Override
  public ValidationAdmissionResult admit(ValidateImage request) {
    return application.admit(request);
  }

  @Override
  public ValidationResult validate(ValidateImage request) {
    return application.validate(request);
  }

  @Override
  public void recordMalformed(String messageId, String fingerprint) {
    application.recordMalformed(messageId, fingerprint);
  }
}
