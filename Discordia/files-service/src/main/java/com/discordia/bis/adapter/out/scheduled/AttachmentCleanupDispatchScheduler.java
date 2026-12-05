package com.discordia.bis.adapter.out.scheduled;

import com.discordia.bis.adapter.service.AttachmentCleanupAdapterService;
import com.discordia.bis.application.exception.InvalidTaskParameters;
import com.discordia.bis.application.port.out.AttachmentCleanupDispatch;
import com.discordia.bis.application.port.out.PeriodicScheduler;
import jakarta.annotation.PreDestroy;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "bis.message-upload.cleanup.enabled", havingValue = "true")
public final class AttachmentCleanupDispatchScheduler implements AttachmentCleanupDispatch {
  private final BoundedTaskExecutor requests = new BoundedTaskExecutor("attachment-dispatch", 2);
  private final BoundedTaskExecutor recovery = new BoundedTaskExecutor("attachment-recovery", 1);
  private final AttachmentCleanupAdapterService dispatch;
  private final PeriodicScheduler.Registration registration;

  public AttachmentCleanupDispatchScheduler(AttachmentCleanupAdapterService dispatch) {
    this.dispatch = dispatch;
    registration = dispatch.startRecovery(() -> submit(recovery, dispatch::recover));
  }

  @Override
  public void wake(UUID uploadId) {
    submit(requests, () -> dispatch.dispatch(uploadId));
  }

  private static void submit(BoundedTaskExecutor executor, Runnable task) {
    try (var capacity = executor.reserve()) {
      if (capacity.size() > 0) capacity.execute(task);
    } catch (InvalidTaskParameters closing) {
      // Un cierre concurrente deja la intención disponible para el próximo despacho.
    }
  }

  @PreDestroy
  void close() {
    registration.close();
    requests.close();
    recovery.close();
  }
}
