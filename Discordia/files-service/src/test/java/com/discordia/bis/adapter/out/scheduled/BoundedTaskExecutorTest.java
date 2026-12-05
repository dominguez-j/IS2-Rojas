package com.discordia.bis.adapter.out.scheduled;

import static org.assertj.core.api.Assertions.*;

import java.time.Duration;
import java.util.concurrent.*;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;

class BoundedTaskExecutorTest {
  @Test
  void executesEachJobOnADistinctNamedVirtualThreadAndRetainsCapacityLimit() throws Exception {
    verifyThreadKindAndCapacity(true);
  }

  @Test
  void executesEachJobOnADistinctPlatformThreadAndRetainsCapacityLimit() throws Exception {
    verifyThreadKindAndCapacity(false);
  }

  private void verifyThreadKindAndCapacity(boolean virtual) throws Exception {
    var first = new CompletableFuture<Thread>();
    var second = new CompletableFuture<Thread>();
    var release = new CountDownLatch(1);
    try (var executor = new BoundedTaskExecutor("tasks", 1, virtual)) {
      try {
        try (var capacity = executor.reserve()) {
          assertThat(capacity.size()).isEqualTo(1);
          capacity.execute(
              () -> {
                first.complete(Thread.currentThread());
                await(release);
              });
        }
        var thread = first.get(5, TimeUnit.SECONDS);
        assertThat(thread.isVirtual()).isEqualTo(virtual);
        assertThat(thread.getName()).startsWith("bis-tasks-");
        try (var unavailable = executor.reserve()) {
          assertThat(unavailable.size()).isZero();
        }
      } finally {
        release.countDown();
      }
      Awaitility.await()
          .atMost(Duration.ofSeconds(5))
          .untilAsserted(
              () -> {
                try (var capacity = executor.reserve()) {
                  assertThat(capacity.size()).isEqualTo(1);
                  capacity.execute(() -> second.complete(Thread.currentThread()));
                }
              });
      assertThat(second.get(5, TimeUnit.SECONDS).isVirtual()).isEqualTo(virtual);
      assertThat(second.get()).isNotSameAs(first.get());
    }
  }

  @Test
  void closingWaitsForAcceptedWorkAndPreventsFurtherAdmissions() throws Exception {
    var started = new CountDownLatch(1);
    var interrupted = new CountDownLatch(1);
    var closed = new CompletableFuture<Void>();
    var release = new CountDownLatch(1);
    var executor = new BoundedTaskExecutor("deletion", 1);
    try (var capacity = executor.reserve()) {
      capacity.execute(
          () -> {
            assertThat(Thread.currentThread().isVirtual()).isTrue();
            started.countDown();
            try {
              release.await();
            } catch (InterruptedException failure) {
              interrupted.countDown();
              Thread.currentThread().interrupt();
            }
          });
    }
    var closer =
        Thread.ofPlatform()
            .start(
                () -> {
                  executor.close();
                  closed.complete(null);
                });
    try {
      assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
      Awaitility.await()
          .atMost(Duration.ofSeconds(5))
          .untilAsserted(
              () -> {
                try (var capacity = executor.reserve()) {
                  assertThat(capacity.size()).isZero();
                }
                assertThat(closed).isNotDone();
              });
    } finally {
      release.countDown();
      closer.join(5000);
      executor.close();
    }
    closed.get(5, TimeUnit.SECONDS);
    assertThat(interrupted.getCount()).isEqualTo(1);
    try (var capacity = executor.reserve()) {
      assertThat(capacity.size()).isZero();
    }
  }

  private static void await(CountDownLatch release) {
    try {
      if (!release.await(5, TimeUnit.SECONDS))
        throw new IllegalStateException("Test release timed out");
    } catch (InterruptedException failure) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(failure);
    }
  }
}
