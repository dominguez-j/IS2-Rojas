package com.discordia.bis.application.usecase.thumbnail.admitThumbnail;

import com.discordia.bis.application.command.thumbnail.admitThumbnail.AdmitThumbnailHandler;
import com.discordia.bis.application.command.validation.completeValidation.CompleteValidation;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.ThumbnailAdmission;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class AdmitThumbnailUseCaseImpl implements AdmitThumbnailUseCase {
  private final AdmitThumbnailHandler admission;

  @Override
  public void handle(CompleteValidation input) {
    var upload = input.validation().upload();
    if (!input.result().isApproved() || !upload.kind().hasThumbnail()) return;
    var source = input.destination().orElseThrow(MessageConflict::new);
    admission.handle(
        new ThumbnailAdmission(upload.id(), upload.source(), source, input.result().isAnimated()));
  }
}
