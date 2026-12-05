package com.discordia.bis.application.usecase.messageUpload.cleanup;

import com.discordia.bis.application.port.out.PeriodicScheduler;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.cleanup.enabled", havingValue = "true")
public final class ScheduleAttachmentCleanupRecoveryUseCaseImpl
    implements ScheduleAttachmentCleanupRecoveryUseCase {
  private final PeriodicScheduler scheduler;

  @Override
  public PeriodicScheduler.Registration handle(Runnable trigger) {
    return scheduler.schedule(trigger, Duration.ofHours(12));
  }
}
