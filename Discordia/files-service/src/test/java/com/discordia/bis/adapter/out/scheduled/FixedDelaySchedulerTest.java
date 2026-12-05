package com.discordia.bis.adapter.out.scheduled;

import static org.assertj.core.api.Assertions.*;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class FixedDelaySchedulerTest {
  @Test
  void recoveryRotatesBatchesAndDropsExhaustedGroups() throws Exception {
    var finished = new CountDownLatch(5);
    var seen = new ArrayList<String>();
    try (var executor = new BoundedTaskExecutor("rotation-test", 1);
        var scheduler = new FixedDelayScheduler()) {
      scheduler.scheduleRecovery(
          executor,
          () -> {
            var batches = new AtomicInteger(3);
            return () -> {
              seen.add("validation");
              finished.countDown();
              return batches.decrementAndGet() > 0;
            };
          });
      scheduler.scheduleRecovery(
          executor,
          () -> {
            var batches = new AtomicInteger(2);
            return () -> {
              seen.add("deletion");
              finished.countDown();
              return batches.decrementAndGet() > 0;
            };
          });
      scheduler.afterSingletonsInstantiated();
      assertThat(finished.await(8, TimeUnit.SECONDS)).isTrue();
      assertThat(seen)
          .isEqualTo(List.of("validation", "deletion", "validation", "deletion", "validation"));
    }
  }

  @Test
  void fixedDelayWaitsForCompletionAndCancellationDoesNotInterruptRunningTask() throws Exception {
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var finished = new CountDownLatch(1);
    var calls = new AtomicInteger();
    try (var scheduler = new FixedDelayScheduler()) {
      var registration =
          scheduler.schedule(
              () -> {
                calls.incrementAndGet();
                entered.countDown();
                try {
                  release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException failure) {
                  Thread.currentThread().interrupt();
                  throw new AssertionError(failure);
                } finally {
                  finished.countDown();
                }
              },
              Duration.ofMillis(10));
      try {
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
        registration.close();
        registration.close();
        assertThat(finished.getCount()).isEqualTo(1);
        assertThat(calls.get()).isEqualTo(1);
      } finally {
        release.countDown();
      }
      assertThat(finished.await(5, TimeUnit.SECONDS)).isTrue();
    }
    assertThat(calls.get()).isEqualTo(1);
  }

  @Test
  void failingCycleDoesNotDisableNextCycles() throws Exception {
    var calls = new AtomicInteger();
    var next = new CountDownLatch(1);
    try (var scheduler = new FixedDelayScheduler()) {
      try (var registration =
          scheduler.schedule(
              () -> {
                if (calls.incrementAndGet() == 1) throw new IllegalStateException("not logged");
                next.countDown();
              },
              Duration.ofMillis(10))) {
        assertThat(next.await(5, TimeUnit.SECONDS)).isTrue();
      }
    }
  }

  @Test
  void invalidPeriodRejectedAndClosedSchedulerRejectsNewRegistrations() {
    var scheduler = new FixedDelayScheduler();
    assertThatThrownBy(() -> scheduler.schedule(() -> {}, Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> scheduler.schedule(null, Duration.ofSeconds(1)))
        .isInstanceOf(IllegalArgumentException.class);
    scheduler.close();
    assertThatThrownBy(() -> scheduler.schedule(() -> {}, Duration.ofSeconds(1)))
        .isInstanceOf(RejectedExecutionException.class);
  }
}
