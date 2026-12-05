package com.discordia.bis.adapter.service;

import com.discordia.bis.application.model.valueObject.AttachmentClosureResult;
import com.discordia.bis.application.model.valueObject.LinkedAttachmentDeletion;
import com.discordia.bis.application.port.in.AttachmentCleanupApplicationService;
import com.discordia.bis.application.port.out.PeriodicScheduler;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.cleanup.enabled", havingValue = "true")
public final class AttachmentCleanupAdapterServiceImpl implements AttachmentCleanupAdapterService {
  private final AttachmentCleanupApplicationService application;

  @Override
  public void execute(UUID uploadId) {
    application.execute(uploadId);
  }

  @Override
  public void acceptClosure(UUID uploadId, AttachmentClosureResult result) {
    application.acceptClosure(uploadId, result);
  }

  @Override
  public void admitDeletion(LinkedAttachmentDeletion command) {
    application.admitDeletion(command);
  }

  @Override
  public void dispatch(UUID uploadId) {
    application.dispatch(uploadId);
  }

  @Override
  public void recover() {
    application.recover();
  }

  @Override
  public PeriodicScheduler.Registration startRecovery(Runnable trigger) {
    return application.startRecovery(trigger);
  }
}
