package com.discordia.bis.adapter.service;

import com.discordia.bis.application.model.valueObject.MessageUploadFinalization;
import com.discordia.bis.application.result.MessageUploadConfirmationResult;
import com.discordia.bis.application.usecase.messageUpload.confirm.ConfirmMessageUploadUseCase;
import com.discordia.bis.application.usecase.messageUpload.replay.ReplayMessageUploadConfirmationUseCase;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.confirmation.enabled", havingValue = "true")
final class MessageUploadAdapterServiceImpl implements MessageUploadAdapterService {
  private final ConfirmMessageUploadUseCase confirmation;
  private final Optional<ReplayMessageUploadConfirmationUseCase> confirmationReplay;

  @Override
  public MessageUploadConfirmationResult confirm(MessageUploadFinalization event) {
    return confirmation.handle(event);
  }

  @Override
  public void replay(UUID uploadId) {
    confirmationReplay.orElseThrow().handle(uploadId);
  }
}
