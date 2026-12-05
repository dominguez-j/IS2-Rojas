package com.discordia.bis.application.command.validation.completeValidation;

import com.discordia.bis.application.exception.InvalidValidationEvent;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import com.discordia.bis.domain.model.ImageValidation;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.util.Optional;

public record CompleteValidation(
    ValidateImage validation, ImageValidation result, Optional<ObjectVersion> destination) {
  public CompleteValidation {
    if (validation == null
        || result == null
        || destination == null
        || result.isApproved() != destination.isPresent()) {
      throw new InvalidValidationEvent();
    }
  }
}
