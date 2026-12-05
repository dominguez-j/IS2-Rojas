package com.discordia.bis.application.usecase.task;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.discordia.bis.adapter.out.scheduled.BoundedTaskExecutor;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.out.TaskExecutor;
import com.discordia.bis.application.result.TaskClaimsResult;
import com.discordia.bis.application.usecase.task.pollTasks.PollTasksUseCase;
import com.discordia.bis.application.usecase.task.pollTasks.PollTasksUseCaseImpl;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;

class PollTasksUseCaseTest {
  private final PollTasksUseCase polling = new PollTasksUseCaseImpl();
  private final Duration lease = Duration.ofMinutes(2);

  @Test
  void onlyClaimsFreeCapacityAndReturnsItAfterCompletion() throws Exception {
    var claims = mock(PollTasksUseCase.ClaimBatch.class);
    var claim = claim();
    when(claims.claim(anyInt(), anyString(), any()))
        .thenReturn(new TaskClaimsResult(List.of(claim)));
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    try (var executor = new BoundedTaskExecutor(1)) {
      try {
        polling.handle(
            TaskPollingFlow.OUTBOX,
            executor,
            claims,
            task -> hold(entered, release),
            "worker",
            lease);
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
        polling.handle(TaskPollingFlow.OUTBOX, executor, claims, task -> {}, "worker", lease);
        verify(claims, times(1)).claim(1, "worker", lease);
      } finally {
        release.countDown();
      }
    }
  }

  @Test
  void refundsUnusedCapacityDatabaseFailuresAndFailedJobsAndStopsAfterClose() {
    var claims = mock(PollTasksUseCase.ClaimBatch.class);
    when(claims.claim(anyInt(), anyString(), any()))
        .thenThrow(new IllegalStateException())
        .thenReturn(new TaskClaimsResult(List.of(claim())))
        .thenReturn(new TaskClaimsResult(List.of()));
    try (var executor = new BoundedTaskExecutor(3)) {
      polling.handle(TaskPollingFlow.OUTBOX, executor, claims, task -> {}, "worker", lease);
      polling.handle(
          TaskPollingFlow.OUTBOX,
          executor,
          claims,
          task -> {
            throw new IllegalStateException();
          },
          "worker",
          lease);
      Awaitility.await()
          .atMost(Duration.ofSeconds(5))
          .untilAsserted(
              () -> {
                try (var capacity = executor.reserve()) {
                  assertThat(capacity.size()).isEqualTo(3);
                }
              });
      polling.handle(TaskPollingFlow.OUTBOX, executor, claims, task -> {}, "worker", lease);
    }
    verify(claims, times(3)).claim(3, "worker", lease);
    var closed = new BoundedTaskExecutor(1);
    closed.close();
    polling.handle(TaskPollingFlow.OUTBOX, closed, claims, task -> {}, "worker", lease);
    verifyNoMoreInteractions(claims);
  }

  @Test
  void oversizedBatchDoesNotExecuteAndSubmissionFailureClosesReservation() {
    var executor = mock(TaskExecutor.class);
    var capacity = mock(TaskExecutor.Capacity.class);
    when(executor.reserve()).thenReturn(capacity);
    when(capacity.size()).thenReturn(1);
    var claims = mock(PollTasksUseCase.ClaimBatch.class);
    when(claims.claim(anyInt(), anyString(), any()))
        .thenReturn(new TaskClaimsResult(List.of(claim(), claim())))
        .thenReturn(new TaskClaimsResult(List.of(claim())));
    polling.handle(TaskPollingFlow.OUTBOX, executor, claims, task -> {}, "worker", lease);
    verify(capacity, never()).execute(any());
    doThrow(new RejectedExecutionException()).when(capacity).execute(any());
    polling.handle(TaskPollingFlow.OUTBOX, executor, claims, task -> {}, "worker", lease);
    verify(capacity, times(2)).close();
  }

  @Test
  void partialDispatchReturnsOnlyUnusedPermits() throws Exception {
    var executor = new BoundedTaskExecutor(2);
    var capacity = executor.reserve();
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    try {
      capacity.execute(() -> hold(entered, release));
      assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
      capacity.close();
      capacity.close();
      try (var free = executor.reserve()) {
        assertThat(free.size()).isEqualTo(1);
      }
      assertThatThrownBy(() -> capacity.execute(() -> {}))
          .isInstanceOf(IllegalArgumentException.class);
    } finally {
      release.countDown();
      executor.close();
    }
  }

  @Test
  void independentExecutorsDoNotShareCapacity() throws Exception {
    var entered = new CountDownLatch(2);
    var release = new CountDownLatch(1);
    var claims = mock(PollTasksUseCase.ClaimBatch.class);
    when(claims.claim(anyInt(), anyString(), any()))
        .thenReturn(new TaskClaimsResult(List.of(claim())));
    try (var outbox = new BoundedTaskExecutor(1);
        var deletion = new BoundedTaskExecutor(1)) {
      try {
        polling.handle(
            TaskPollingFlow.OUTBOX,
            outbox,
            claims,
            task -> hold(entered, release),
            "outbox",
            lease);
        polling.handle(
            TaskPollingFlow.DELETION,
            deletion,
            claims,
            task -> hold(entered, release),
            "deletion",
            lease);
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
        polling.handle(TaskPollingFlow.OUTBOX, outbox, claims, task -> {}, "outbox", lease);
        polling.handle(TaskPollingFlow.DELETION, deletion, claims, task -> {}, "deletion", lease);
        verify(claims).claim(1, "outbox", lease);
        verify(claims).claim(1, "deletion", lease);
      } finally {
        release.countDown();
      }
    }
  }

  private static TaskClaim claim() {
    return new TaskClaim(
        UUID.randomUUID(), TaskKind.PUBLISH_OUTBOX, "{}", UUID.randomUUID(), Instant.now());
  }

  private static void hold(CountDownLatch entered, CountDownLatch release) {
    entered.countDown();
    try {
      if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException();
    } catch (InterruptedException failure) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(failure);
    }
  }
}
