package com.discordia.bis.application.service;

import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.port.in.ThumbnailApplicationService;
import com.discordia.bis.application.result.PollingRegistrationResult;
import com.discordia.bis.application.usecase.thumbnail.dispatchThumbnail.ThumbnailTaskDispatch;
import com.discordia.bis.application.usecase.thumbnail.executeThumbnail.ExecuteThumbnailUseCase;
import com.discordia.bis.application.usecase.thumbnail.pollMissingThumbnails.PollMissingThumbnailsUseCase;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Delega el flujo completo a aplicación, sin acceder a repositorios ni integraciones. */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.thumbnail.enabled", havingValue = "true")
public final class ThumbnailApplicationServiceImpl implements ThumbnailApplicationService {
  private final ExecuteThumbnailUseCase execution;
  private final Optional<PollMissingThumbnailsUseCase> recovery;
  private final Optional<ThumbnailTaskDispatch> dispatch;

  @Override
  public void wakeThumbnail(UUID taskId) {
    dispatch.orElseThrow().getWake().handle(taskId);
  }

  @Override
  public void executeThumbnail(UUID taskId) {
    dispatch.orElseThrow().getExecution().handle(taskId);
  }

  @Override
  public PollingRegistrationResult startThumbnailRecovery() {
    return new PollingRegistrationResult(dispatch.orElseThrow().getRecovery().handle());
  }

  @Override
  public void execute(TaskClaim claim) {
    execution.handle(claim);
  }

  @Override
  public PollingRegistrationResult startMissingThumbnailRecovery(Duration period) {
    return recovery.orElseThrow().handle(period);
  }
}
