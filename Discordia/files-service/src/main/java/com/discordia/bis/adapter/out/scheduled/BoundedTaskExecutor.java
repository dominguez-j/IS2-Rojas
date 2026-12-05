package com.discordia.bis.adapter.out.scheduled;

import com.discordia.bis.adapter.out.logging.FailureDiagnostics;
import com.discordia.bis.application.exception.InvalidTaskParameters;
import com.discordia.bis.application.port.out.TaskExecutor;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;

/** Un hilo por trabajo admitido, virtual o platform según el flujo; capacidad local acotada. */
@Slf4j
public final class BoundedTaskExecutor implements TaskExecutor, AutoCloseable {
  private final ExecutorService executor;
  private final Semaphore permits;
  private final int concurrency;
  private boolean closed;

  public BoundedTaskExecutor(int concurrency) {
    this("tasks", concurrency);
  }

  public BoundedTaskExecutor(String name, int concurrency) {
    this(name, concurrency, true);
  }

  /** Selecciona hilos virtuales para I/O o tradicionales para procesamiento de imágenes. */
  public BoundedTaskExecutor(String name, int concurrency, boolean virtual) {
    if (name == null || name.isBlank() || concurrency < 1) throw new InvalidTaskParameters();
    this.concurrency = concurrency;
    executor =
        Executors.newThreadPerTaskExecutor(
            virtual
                ? Thread.ofVirtual().name("bis-" + name + "-", 0).factory()
                : Thread.ofPlatform().name("bis-" + name + "-", 0).factory());
    permits = new Semaphore(concurrency);
  }

  @Override
  public synchronized Capacity reserve() {
    int size = 0;
    while (!closed && size < concurrency && permits.tryAcquire()) size++;
    return new Reservation(size);
  }

  private final class Reservation implements Capacity {
    private final int size;
    private int remaining;

    private Reservation(int size) {
      this.size = size;
      remaining = size;
    }

    @Override
    public int size() {
      return size;
    }

    @Override
    public void execute(Runnable task) {
      Objects.requireNonNull(task);
      synchronized (BoundedTaskExecutor.this) {
        if (remaining == 0 || closed) throw new InvalidTaskParameters();
        executor.execute(() -> run(task));
        remaining--;
      }
    }

    @Override
    public void close() {
      synchronized (BoundedTaskExecutor.this) {
        permits.release(remaining);
        remaining = 0;
      }
    }
  }

  private void run(Runnable task) {
    try {
      task.run();
    } catch (RuntimeException failure) {
      var entry =
          log.atWarn()
              .addKeyValue("event.action", "task.execute")
              .addKeyValue("error.code", "DURABLE_TASK_FAILED")
              .addKeyValue("error.type", failure.getClass().getSimpleName());
      FailureDiagnostics.describe(failure).forEach(entry::addKeyValue);
      entry.log(
          "Task execution escaped its flow; uncompleted durable work can be recovered after lease expiry");
    } finally {
      permits.release();
    }
  }

  @Override
  public void close() {
    synchronized (this) {
      closed = true;
      executor.shutdown();
    }
    try {
      if (!executor.awaitTermination(15, TimeUnit.SECONDS)) executor.shutdownNow();
    } catch (InterruptedException failure) {
      executor.shutdownNow();
      Thread.currentThread().interrupt();
    }
  }
}
