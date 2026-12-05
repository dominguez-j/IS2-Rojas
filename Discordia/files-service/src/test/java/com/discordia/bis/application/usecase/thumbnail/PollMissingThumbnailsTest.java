package com.discordia.bis.application.usecase.thumbnail;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.discordia.bis.adapter.out.scheduled.thumbnail.MissingThumbnailRecoveryPoller;
import com.discordia.bis.adapter.service.ThumbnailAdapterService;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.result.PollingRegistrationResult;
import com.discordia.bis.application.usecase.task.pollTasks.PollTasksUseCaseImpl;
import com.discordia.bis.application.usecase.thumbnail.pollMissingThumbnails.PollMissingThumbnailsUseCaseImpl;
import com.discordia.bis.application.usecase.thumbnail.recoverMissingThumbnails.RecoverMissingThumbnailsUseCase;
import com.discordia.bis.support.DirectTransactions;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;

class PollMissingThumbnailsTest {
  PeriodicScheduler scheduler = mock(PeriodicScheduler.class);
  TaskExecutor executor = mock(TaskExecutor.class);
  TaskExecutor.Capacity capacity = mock(TaskExecutor.Capacity.class);
  TaskRepository tasks = mock(TaskRepository.class);
  TimeProvider clock = mock(TimeProvider.class);
  PayloadService payloads = mock(PayloadService.class);
  ConfigVault config = mock(ConfigVault.class);
  RecoverMissingThumbnailsUseCase recovery = mock(RecoverMissingThumbnailsUseCase.class);
  PeriodicScheduler.Registration registration = mock(PeriodicScheduler.Registration.class);

  @BeforeEach
  void setup() {
    when(config.thumbnailEnabled()).thenReturn(true);
    when(config.recoverMissingThumbnailFeatureEnabled()).thenReturn(true);
    when(config.missingThumbnailRecoveryInterval()).thenReturn(Duration.ofMinutes(15));
    when(config.thumbnailLease()).thenReturn(Duration.ofMinutes(5));
    when(executor.reserve()).thenReturn(capacity);
    when(capacity.size()).thenReturn(1);
    doAnswer(
            call -> {
              call.getArgument(0, Runnable.class).run();
              return null;
            })
        .when(capacity)
        .execute(any());
    when(payloads.buildPayloadFromMap(anyMap())).thenReturn("{\"synthetic\":true}");
    when(tasks.claimTasksWithKind(anySet(), anyInt(), anyString(), any())).thenReturn(List.of());
    when(scheduler.schedule(any(), any())).thenReturn(registration);
  }

  Runnable start() {
    var usecase =
        new PollMissingThumbnailsUseCaseImpl(
            scheduler,
            executor,
            new PollTasksUseCaseImpl(),
            tasks,
            new DirectTransactions(),
            clock,
            payloads,
            config,
            recovery);
    usecase.handle(Duration.ofSeconds(1));
    var callback = ArgumentCaptor.forClass(Runnable.class);
    verify(scheduler).schedule(callback.capture(), eq(Duration.ofSeconds(1)));
    return callback.getValue();
  }

  @Test
  void periodicChecksUseDatabaseWindowsAndDispatchOnlyRecoveryClaims() {
    when(clock.now())
        .thenReturn(
            Instant.parse("2026-11-02T14:00:00Z"),
            Instant.parse("2026-11-02T14:14:59Z"),
            Instant.parse("2026-11-02T14:15:00Z"));
    var claim =
        new TaskClaim(
            UUID.randomUUID(),
            TaskKind.RECOVER_MISSING_THUMBNAILS,
            "{}",
            UUID.randomUUID(),
            Instant.now().plusSeconds(300));
    when(tasks.claimTasksWithKind(anySet(), anyInt(), anyString(), any()))
        .thenReturn(List.of(claim), List.of(), List.of());
    var callback = start();
    callback.run();
    callback.run();
    callback.run();
    var keys = ArgumentCaptor.forClass(String.class);
    var dates = ArgumentCaptor.forClass(Instant.class);
    verify(tasks, times(3))
        .enqueueTask(
            keys.capture(), eq(TaskKind.RECOVER_MISSING_THUMBNAILS), anyString(), dates.capture());
    assertThat(keys.getAllValues().get(0))
        .isEqualTo(keys.getAllValues().get(1))
        .isNotEqualTo(keys.getAllValues().get(2));
    assertThat(dates.getAllValues())
        .containsExactly(
            Instant.parse("2026-11-02T14:00:00Z"),
            Instant.parse("2026-11-02T14:00:00Z"),
            Instant.parse("2026-11-02T14:15:00Z"));
    verify(recovery).handle(claim);
    verify(tasks, times(3))
        .claimTasksWithKind(
            eq(Set.of(TaskKind.RECOVER_MISSING_THUMBNAILS)),
            eq(1),
            startsWith("thumbnail-recovery-"),
            eq(Duration.ofMinutes(5)));
    verify(capacity, times(3)).close();
  }

  @Test
  void claimFailureIdentifiesRecoveryBeforeAnyTaskIsAvailable() {
    when(clock.now()).thenReturn(Instant.parse("2026-11-02T14:00:00Z"));
    when(tasks.claimTasksWithKind(anySet(), anyInt(), anyString(), any()))
        .thenThrow(new IllegalStateException());
    var logger = (Logger) LoggerFactory.getLogger(PollTasksUseCaseImpl.class);
    var logs = new ListAppender<ILoggingEvent>();
    logs.start();
    logger.addAppender(logs);
    try {
      start().run();
      assertThat(logs.list)
          .singleElement()
          .satisfies(
              event ->
                  assertThat(event.getKeyValuePairs())
                      .anySatisfy(
                          pair -> {
                            assertThat(pair.key).isEqualTo("labels.workflow");
                            assertThat(pair.value).isEqualTo("THUMBNAIL_RECOVERY");
                          }));
      verifyNoInteractions(recovery);
    } finally {
      logger.detachAppender(logs);
      logs.stop();
    }
  }

  @Test
  void disabledFlagOrGenerationOffDoesNotReadOrAdmitAnything() {
    var callback = start();
    when(config.recoverMissingThumbnailFeatureEnabled()).thenReturn(false);
    callback.run();
    when(config.recoverMissingThumbnailFeatureEnabled()).thenReturn(true);
    when(config.thumbnailEnabled()).thenReturn(false);
    callback.run();
    verifyNoInteractions(executor, tasks, clock, recovery);
  }

  @Test
  void noLocalCapacityDoesNotClaimOrReadDatabaseAndPollerClosesRegistration() {
    when(capacity.size()).thenReturn(0);
    start().run();
    verifyNoInteractions(tasks, clock, recovery);
    var service = mock(ThumbnailAdapterService.class);
    when(config.thumbnailPollInterval()).thenReturn(Duration.ofSeconds(1));
    when(service.startMissingThumbnailRecovery(any()))
        .thenReturn(new PollingRegistrationResult(registration));
    try (var ignored = new MissingThumbnailRecoveryPoller(service, config)) {
      verify(service).startMissingThumbnailRecovery(Duration.ofSeconds(1));
    }
    verify(registration).close();
  }
}
