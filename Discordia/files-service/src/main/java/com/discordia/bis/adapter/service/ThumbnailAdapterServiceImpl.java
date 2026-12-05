package com.discordia.bis.adapter.service;

import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.port.in.ThumbnailApplicationService;
import com.discordia.bis.application.result.PollingRegistrationResult;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Delegador del adaptador periódico; no decide capacidad ni transiciones. */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.thumbnail.enabled", havingValue = "true")
public final class ThumbnailAdapterServiceImpl implements ThumbnailAdapterService {
  private final ThumbnailApplicationService service;

  @Override
  public void wakeThumbnail(UUID taskId) {
    service.wakeThumbnail(taskId);
  }

  @Override
  public void executeThumbnail(UUID taskId) {
    service.executeThumbnail(taskId);
  }

  @Override
  public PollingRegistrationResult startThumbnailRecovery() {
    return service.startThumbnailRecovery();
  }

  @Override
  public void execute(TaskClaim claim) {
    service.execute(claim);
  }

  @Override
  public PollingRegistrationResult startMissingThumbnailRecovery(Duration period) {
    return service.startMissingThumbnailRecovery(period);
  }
}
