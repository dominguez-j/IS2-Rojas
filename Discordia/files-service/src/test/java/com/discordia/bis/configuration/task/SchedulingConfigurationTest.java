package com.discordia.bis.configuration.task;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.discordia.bis.application.port.in.*;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.configuration.vault.VaultConfiguration;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class SchedulingConfigurationTest {
  @Test
  void allocatesSeparateExecutorsForEachWorkerFlow() {
    new ApplicationContextRunner()
        .withInitializer(
            context ->
                context
                    .getBeanFactory()
                    .setConversionService(ApplicationConversionService.getSharedInstance()))
        .withUserConfiguration(SchedulingConfiguration.class, VaultConfiguration.class)
        .withPropertyValues(
            "bis.validation.enabled=true",
            "bis.deletion.enabled=true",
            "bis.validation.pending-bucket=pending",
            "bis.validation.validated-bucket=validated",
            "bis.validation.outbox-concurrency=2",
            "bis.validation.outbox-lease=2m",
            "bis.validation.confirm-timeout=10s",
            "bis.deletion.concurrency=2",
            "bis.deletion.lease=2m")
        .run(
            context -> {
              assertThat(context).hasNotFailed().hasSingleBean(PeriodicScheduler.class);
              assertThat(context.getBeansOfType(TaskExecutor.class)).hasSize(3);
              for (var name : List.of("outbox", "deletion", "validation")) {
                var executingThread = new CompletableFuture<Thread>();
                try (var capacity =
                    context.getBean(name + "TaskExecutor", TaskExecutor.class).reserve()) {
                  capacity.execute(() -> executingThread.complete(Thread.currentThread()));
                }
                assertThat(executingThread)
                    .succeedsWithin(Duration.ofSeconds(5))
                    .satisfies(
                        thread -> {
                          assertThat(thread.isVirtual()).isEqualTo(!name.equals("validation"));
                          assertThat(thread.getName()).startsWith("bis-" + name + "-");
                        });
              }
            });
  }

  @Test
  void disabledFlowsDoNotAllocateExecutorsOrScheduler() {
    new ApplicationContextRunner()
        .withUserConfiguration(SchedulingConfiguration.class)
        .run(
            context ->
                assertThat(context)
                    .doesNotHaveBean(TaskExecutor.class)
                    .doesNotHaveBean(PeriodicScheduler.class));
  }
}
