package com.discordia.bis.application.command.upload.lockUploadForDeletionRequest;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.factory.uploadControl.UploadControlFactory;
import com.discordia.bis.application.model.valueObject.DeletionRequest;
import com.discordia.bis.application.port.out.UploadControlRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public class LockUploadDeletionRequestHandlerImpl implements LockUploadForDeletionRequestHandler {
  private final UploadControlRepository uploadControlRepository;
  private final UploadControlFactory uploadControlFactory;

  @Override
  public void handle(DeletionRequest deletionRequest) {
    this.uploadControlRepository.insertIfAbsent(
        this.uploadControlFactory.empty(deletionRequest.uploadId()), true);
    var control =
        this.uploadControlRepository
            .lockById(deletionRequest.uploadId())
            .orElseThrow(MessageConflict::new);
    if (control.deletionRequestedAt() == null) {
      this.uploadControlRepository.markDeleteRequested(control);
    }
  }
}
