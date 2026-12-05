package com.discordia.bis.application.usecase.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.discordia.bis.application.model.valueObject.RecoveryTaskTiming;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.model.valueObject.TaskKind;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.PeriodicScheduler;
import com.discordia.bis.application.port.out.TaskExecutor;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.result.PublicationResult;
import com.discordia.bis.application.usecase.outbox.dispatchOutbox.OutboxTaskDispatch;
import com.discordia.bis.application.usecase.outbox.publishPendingEvent.PublishPendingEventUseCase;
import com.discordia.bis.application.usecase.task.dispatchBrokerTask.RecoveryDispatchLog;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;

class OutboxTaskDispatchTest {
  private static final TaskKind KIND = TaskKind.PUBLISH_OUTBOX;
  private static final Duration LEASE = Duration.ofMinutes(2);
  private final TaskRepository tasks = mock(TaskRepository.class);
  private final PublishPendingEventUseCase publication = mock(PublishPendingEventUseCase.class);
  private final PeriodicScheduler scheduler = mock(PeriodicScheduler.class);
  private final TaskExecutor executor = mock(TaskExecutor.class);
  private final TaskExecutor.Capacity capacity = mock(TaskExecutor.Capacity.class);
  private final ArrayDeque<Runnable> signals = new ArrayDeque<>();
  private OutboxTaskDispatch dispatch;

  @BeforeEach
  void setUp() {
    var config = mock(ConfigVault.class);
    when(config.outboxLease()).thenReturn(LEASE);
    when(executor.reserve()).thenReturn(capacity);
    when(capacity.size()).thenReturn(1);
    doAnswer(
            call -> {
              call.getArgument(0, Runnable.class).run();
              return null;
            })
        .when(capacity)
        .execute(any());
    when(scheduler.scheduleOnce(any(), any())).thenAnswer(call -> signals.add(call.getArgument(0)));
    dispatch = new OutboxTaskDispatch(tasks, publication, scheduler, executor, config);
  }

  @Test
  void wakesOnlyTheSpecificTaskAndSchedulesItsTechnicalRetry() {
    var claim = claim();
    var delay = Duration.ofSeconds(10);
    when(tasks.claimTask(eq(claim.taskId()), eq(KIND), anyString(), eq(LEASE)))
        .thenReturn(Optional.of(claim));
    when(publication.handle(claim))
        .thenReturn(new PublicationResult(false, Optional.of(delay)), new PublicationResult(true));

    dispatch.getWake().handle(claim.taskId());
    verifyNoInteractions(tasks);
    signals.remove().run();
    verify(scheduler).scheduleOnce(any(), eq(delay));
    assertThat(signals).hasSize(1);
    signals.remove().run();
    verify(publication, times(2)).handle(claim);
    assertThat(signals).isEmpty();
  }

  @Test
  void rechecksAnUnclaimedTechnicalRetryOnlyOnce() {
    var claim = claim();
    when(tasks.claimTask(eq(claim.taskId()), eq(KIND), anyString(), eq(LEASE)))
        .thenReturn(Optional.of(claim), Optional.empty());
    when(publication.handle(claim))
        .thenReturn(new PublicationResult(false, Optional.of(Duration.ofSeconds(10))));

    dispatch.getWake().handle(claim.taskId());
    signals.remove().run();
    signals.remove().run();
    verify(scheduler).scheduleOnce(any(), eq(Duration.ofMillis(250)));
    signals.remove().run();

    verify(tasks, times(3)).claimTask(eq(claim.taskId()), eq(KIND), anyString(), eq(LEASE));
    verify(publication).handle(claim);
    assertThat(signals).isEmpty();
  }

  @Test
  void recoveryDrainsTheWholeWindowAndCannotClaimItTwice() {
    var cutoff = Instant.now();
    var first = claim();
    var second = claim();
    when(tasks.startDispatchRecovery(KIND)).thenReturn(Optional.of(cutoff), Optional.empty());
    when(tasks.claimRecoveryTask(eq(KIND), eq(cutoff), anyString(), eq(LEASE)))
        .thenReturn(Optional.of(first), Optional.of(second), Optional.empty());
    when(publication.handle(any())).thenReturn(new PublicationResult(true));
    var callback = ArgumentCaptor.<Supplier<BooleanSupplier>>captor();

    dispatch.getRecovery().handle();
    verify(scheduler).scheduleRecovery(eq(executor), callback.capture());
    var window = callback.getValue().get();
    assertThat(window.getAsBoolean()).isTrue();
    assertThat(window.getAsBoolean()).isTrue();
    assertThat(window.getAsBoolean()).isFalse();
    assertThat(callback.getValue().get().getAsBoolean()).isFalse();

    var order = inOrder(publication);
    order.verify(publication).handle(first);
    order.verify(publication).handle(second);
    order.verifyNoMoreInteractions();
    verify(tasks, times(3)).claimRecoveryTask(eq(KIND), eq(cutoff), anyString(), eq(LEASE));
  }

  @Test
  void recoveryWarnsOnlyWhenBothRegistrationAndEligibilityAreOldEnough() {
    var cutoff = Instant.now();
    var old = cutoff.minus(Duration.ofMinutes(15));
    var recent = cutoff.minusSeconds(1);
    var delayed = recoveryClaim(old, old, cutoff);
    var newlyEligible = recoveryClaim(old, recent, cutoff);
    var newlyAdmitted = recoveryClaim(recent, old, cutoff);
    when(tasks.startDispatchRecovery(KIND)).thenReturn(Optional.of(cutoff));
    when(tasks.claimRecoveryTask(eq(KIND), eq(cutoff), anyString(), eq(LEASE)))
        .thenReturn(
            Optional.of(delayed),
            Optional.of(newlyEligible),
            Optional.of(newlyAdmitted),
            Optional.empty());
    when(publication.handle(any())).thenReturn(new PublicationResult(true));
    var callback = ArgumentCaptor.<Supplier<BooleanSupplier>>captor();
    dispatch.getRecovery().handle();
    verify(scheduler).scheduleRecovery(eq(executor), callback.capture());

    var logger = (Logger) LoggerFactory.getLogger(RecoveryDispatchLog.class);
    var logs = new ListAppender<ILoggingEvent>();
    logs.start();
    logger.addAppender(logs);
    try {
      var window = callback.getValue().get();
      assertThat(window.getAsBoolean()).isTrue();
      assertThat(window.getAsBoolean()).isTrue();
      assertThat(window.getAsBoolean()).isTrue();
      assertThat(window.getAsBoolean()).isFalse();
      assertThat(logs.list)
          .singleElement()
          .satisfies(
              event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getKeyValuePairs())
                    .anyMatch(
                        pair -> pair.key.equals("task_id") && pair.value.equals(delayed.taskId()));
              });
    } finally {
      logger.detachAppender(logs);
      logs.stop();
    }
    verify(publication, times(3)).handle(any());
  }

  @Test
  void waitsForLocalCapacityWithoutQueryingPostgres() {
    when(capacity.size()).thenReturn(0, 1);
    var claim = claim();
    when(tasks.claimTask(eq(claim.taskId()), eq(KIND), anyString(), eq(LEASE)))
        .thenReturn(Optional.of(claim));
    when(publication.handle(claim)).thenReturn(new PublicationResult(true));

    dispatch.getWake().handle(claim.taskId());
    signals.remove().run();
    verifyNoInteractions(tasks);
    signals.remove().run();
    verify(publication).handle(claim);
  }

  private static TaskClaim claim() {
    return new TaskClaim(
        UUID.randomUUID(), KIND, "{}", UUID.randomUUID(), Instant.now().plus(LEASE));
  }

  private static TaskClaim recoveryClaim(Instant created, Instant eligible, Instant observed) {
    var id = UUID.randomUUID();
    return new TaskClaim(
        id,
        KIND,
        "{}",
        UUID.randomUUID(),
        observed.plus(LEASE),
        Optional.of(new RecoveryTaskTiming(id, created, eligible, observed)));
  }
}
