package com.discordia.bis.application.usecase.thumbnail.pollMissingThumbnails;

import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.result.*;
import com.discordia.bis.application.usecase.task.pollTasks.PollTasksUseCase;
import com.discordia.bis.application.usecase.thumbnail.recoverMissingThumbnails.RecoverMissingThumbnailsUseCase;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "bis.thumbnail.recovery.enabled", havingValue = "true")
public final class PollMissingThumbnailsUseCaseImpl implements PollMissingThumbnailsUseCase {
  private final PeriodicScheduler scheduler;
  private final TaskExecutor executor;
  private final PollTasksUseCase polling;
  private final TaskRepository tasks;
  private final TransactionManager transactions;
  private final TimeProvider clock;
  private final PayloadService payloads;
  private final ConfigVault config;
  private final RecoverMissingThumbnailsUseCase recovery;
  private final String owner = "thumbnail-recovery-" + UUID.randomUUID();

  public PollMissingThumbnailsUseCaseImpl(
      PeriodicScheduler scheduler,
      @Qualifier("thumbnailRecoveryTaskExecutor") TaskExecutor executor,
      PollTasksUseCase polling,
      TaskRepository tasks,
      TransactionManager transactions,
      TimeProvider clock,
      PayloadService payloads,
      ConfigVault config,
      RecoverMissingThumbnailsUseCase recovery) {
    this.scheduler = scheduler;
    this.executor = executor;
    this.polling = polling;
    this.tasks = tasks;
    this.transactions = transactions;
    this.clock = clock;
    this.payloads = payloads;
    this.config = config;
    this.recovery = recovery;
  }

  @Override
  public PollingRegistrationResult handle(Duration period) {
    return new PollingRegistrationResult(scheduler.schedule(this::poll, period));
  }

  private void poll() {
    if (!config.thumbnailEnabled() || !config.recoverMissingThumbnailFeatureEnabled()) return;
    polling.handle(
        TaskPollingFlow.THUMBNAIL_RECOVERY,
        executor,
        (capacity, worker, lease) ->
            transactions.transact(
                () -> {
                  var window =
                      ThumbnailRecoveryWindow.containing(
                          clock.now(), config.missingThumbnailRecoveryInterval());
                  tasks.enqueueTask(
                      window.taskKey(),
                      TaskKind.RECOVER_MISSING_THUMBNAILS,
                      payloads.buildPayloadFromMap(
                          Map.of("window_start", window.startsAt().toString())),
                      window.startsAt());
                  return new TaskClaimsResult(
                      tasks.claimTasksWithKind(
                          Set.of(TaskKind.RECOVER_MISSING_THUMBNAILS), capacity, worker, lease));
                }),
        recovery::handle,
        owner,
        config.thumbnailLease());
  }
}
