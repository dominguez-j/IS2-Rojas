package com.discordia.bis.application.command.validation.lockValidationUpload;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.UploadControl;
import com.discordia.bis.application.port.out.UploadControlRepository;
import com.discordia.bis.application.result.UploadControlResult;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImage;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Crea si falta y bloquea el control de la generación recibida; requiere transacción activa. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class LockValidationUploadHandlerImpl implements LockValidationUploadHandler {
  private final UploadControlRepository uploads;

  @Override
  public UploadControlResult handle(ValidateImage input) {
    var source = input.upload().source();
    uploads.insertIfAbsent(
        new UploadControl(
            input.upload().id(), source.bucket(), source.object(), source.generation(), null, null),
        false);
    var control = uploads.lockById(input.upload().id()).orElseThrow(MessageConflict::new);
    control.requireSource(input.upload());
    return new UploadControlResult(control);
  }
}
