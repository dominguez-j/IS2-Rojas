package com.discordia.bis.application.service;

import com.discordia.bis.application.model.valueObject.AttachmentClosureResult;
import com.discordia.bis.application.model.valueObject.LinkedAttachmentDeletion;
import com.discordia.bis.application.port.in.AttachmentCleanupApplicationService;
import com.discordia.bis.application.port.out.PeriodicScheduler;
import com.discordia.bis.application.usecase.messageUpload.cleanup.*;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.cleanup.enabled", havingValue = "true")
public final class AttachmentCleanupApplicationServiceImpl
    implements AttachmentCleanupApplicationService {
  // La programación se registra al construir el adaptador que recibe despertares.
  private final ObjectProvider<ExecuteAttachmentCleanupUseCase> execution;
  private final ObjectProvider<AcceptAttachmentClosureUseCase> closure;
  private final ObjectProvider<LinkedAttachmentDeletionUseCase> linkedDeletion;
  private final DispatchAttachmentCleanupUseCase dispatch;
  private final RecoverAttachmentCleanupUseCase recovery;
  private final ScheduleAttachmentCleanupRecoveryUseCase schedule;

  @Override
  public void execute(UUID uploadId) {
    execution.getObject().handle(uploadId);
  }

  @Override
  public void acceptClosure(UUID uploadId, AttachmentClosureResult result) {
    closure.getObject().handle(uploadId, result);
  }

  @Override
  public void admitDeletion(LinkedAttachmentDeletion command) {
    linkedDeletion.getObject().admit(command);
  }

  @Override
  public void dispatch(UUID uploadId) {
    dispatch.handle(uploadId);
  }

  @Override
  public void recover() {
    recovery.handle();
  }

  @Override
  public PeriodicScheduler.Registration startRecovery(Runnable trigger) {
    return schedule.handle(trigger);
  }
}
