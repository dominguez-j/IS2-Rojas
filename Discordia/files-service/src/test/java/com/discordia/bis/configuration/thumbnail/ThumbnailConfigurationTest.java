package com.discordia.bis.configuration.thumbnail;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.bis.adapter.in.messaging.ThumbnailWorkReceiver;
import com.discordia.bis.adapter.out.scheduled.thumbnail.MissingThumbnailRecoveryPoller;
import com.discordia.bis.adapter.out.scheduled.thumbnail.ThumbnailDispatchTrigger;
import com.discordia.bis.adapter.service.ThumbnailAdapterService;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.result.PollingRegistrationResult;
import com.discordia.bis.configuration.task.SchedulingConfiguration;
import com.discordia.bis.configuration.vault.VaultConfiguration;
import com.google.auth.oauth2.*;
import com.google.cloud.storage.*;
import io.imagekit.lib.Helper;
import java.time.*;
import java.util.Date;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class ThumbnailConfigurationTest {
  @Test
  void eventFlagControlsDispatchIndependentlyOfMissingThumbnailRecovery() {
    var service = mock(ThumbnailAdapterService.class);
    var registration = new PollingRegistrationResult(() -> {});
    when(service.startThumbnailRecovery()).thenReturn(registration);
    when(service.startMissingThumbnailRecovery(any())).thenReturn(registration);
    var config = mock(ConfigVault.class);
    when(config.thumbnailPollInterval()).thenReturn(Duration.ofSeconds(1));
    var modes =
        new ApplicationContextRunner()
            .withUserConfiguration(
                MissingThumbnailRecoveryPoller.class, ThumbnailDispatchConfiguration.class)
            .withPropertyValues("bis.thumbnail.enabled=true", "bis.thumbnail.recovery.enabled=true")
            .withBean(ThumbnailAdapterService.class, () -> service)
            .withBean(ConfigVault.class, () -> config)
            .withBean("thumbnailTaskExecutor", TaskExecutor.class, () -> mock(TaskExecutor.class))
            .withBean(ConnectionFactory.class, () -> mock(ConnectionFactory.class));
    modes.run(
        context ->
            assertThat(context)
                .doesNotHaveBean(ThumbnailDispatchTrigger.class)
                .hasSingleBean(MissingThumbnailRecoveryPoller.class)
                .doesNotHaveBean(ThumbnailWorkReceiver.class));
    modes
        .withPropertyValues("bis.thumbnail.event-dispatch=true")
        .run(
            context ->
                assertThat(context)
                    .hasSingleBean(ThumbnailDispatchTrigger.class)
                    .hasSingleBean(MissingThumbnailRecoveryPoller.class)
                    .hasSingleBean(ThumbnailWorkReceiver.class));
    verify(service).startThumbnailRecovery();
    verify(service, times(2)).startMissingThumbnailRecovery(Duration.ofSeconds(1));
  }

  ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withInitializer(
              context ->
                  context
                      .getBeanFactory()
                      .setConversionService(ApplicationConversionService.getSharedInstance()))
          .withUserConfiguration(
              VaultConfiguration.class,
              ThumbnailConfiguration.class,
              SchedulingConfiguration.class);

  @Test
  void defaultOffDoesNotRequireKeysOrCreateImagekitClients() {
    runner.run(
        context -> {
          assertThat(context)
              .hasNotFailed()
              .doesNotHaveBean(Helper.class)
              .doesNotHaveBean("thumbnailTaskExecutor");
          assertThat(context.getBean(ConfigVault.class).thumbnailEnabled()).isFalse();
          assertThat(context.getBean(ConfigVault.class).recoverMissingThumbnailFeatureEnabled())
              .isFalse();
          assertThat(context).doesNotHaveBean("thumbnailRecoveryTaskExecutor");
          assertThat(context.getBean(SecretVault.class).imagekitPrivateKey()).isEmpty();
        });
  }

  @Test
  void recoveryHasSeparateSingleVirtualPermitAndValidatedDefaults() {
    enabled()
        .withPropertyValues("bis.thumbnail.recovery.enabled=true")
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              var config = context.getBean(ConfigVault.class);
              assertThat(config.recoverMissingThumbnailFeatureEnabled()).isTrue();
              assertThat(config.missingThumbnailRecoveryInterval())
                  .isEqualTo(Duration.ofMinutes(15));
              assertThat(config.missingThumbnailRecoveryBatchSize()).isEqualTo(100);
              var executor = context.getBean("thumbnailRecoveryTaskExecutor", TaskExecutor.class);
              var thread = new CompletableFuture<Thread>();
              try (var capacity = executor.reserve()) {
                assertThat(capacity.size()).isEqualTo(1);
                capacity.execute(() -> thread.complete(Thread.currentThread()));
              }
              assertThat(thread.get(2, TimeUnit.SECONDS).isVirtual()).isTrue();
            });
  }

  @Test
  void recoveryRejectsDisabledGenerationInvalidPeriodAndUnboundedBatch() {
    runner
        .withPropertyValues("bis.thumbnail.recovery.enabled=true")
        .run(context -> assertThat(context).hasFailed());
    enabled()
        .withPropertyValues("bis.thumbnail.recovery.enabled=true", "bis.thumbnail.poll-interval=0s")
        .run(context -> assertThat(context).hasFailed());
    enabled()
        .withPropertyValues(
            "bis.thumbnail.recovery.enabled=true", "bis.thumbnail.recovery.interval=0s")
        .run(context -> assertThat(context).hasFailed());
    enabled()
        .withPropertyValues(
            "bis.thumbnail.recovery.enabled=true", "bis.thumbnail.recovery.batch-size=1001")
        .run(context -> assertThat(context).hasFailed());
  }

  ApplicationContextRunner enabled() {
    var storage = mock(Storage.class);
    var credentials =
        GoogleCredentials.create(
            new AccessToken("synthetic-not-real", Date.from(Instant.now().plusSeconds(600))));
    when(storage.getOptions())
        .thenReturn(StorageOptions.http().setCredentials(credentials).build());
    return runner
        .withBean(Storage.class, () -> storage)
        .withPropertyValues(
            "bis.thumbnail.enabled=true",
            "bis.google.storage.enabled=true",
            "bis.tasks.enabled=true",
            "bis.validation.pending-bucket=pending",
            "bis.validation.validated-bucket=validated",
            "bis.thumbnail.endpoint=https://ik.imagekit.io/synthetic/bis-tn",
            "bis.thumbnail.signer=synthetic@synthetic.iam.gserviceaccount.com",
            "vault.secret.imagekit-private-key=synthetic-not-real");
  }

  @Test
  void thumbnailOnlyWorkerHasTwoVirtualPermitsAndDoesNotRequireValidationWorker() {
    enabled()
        .run(
            context -> {
              assertThat(context)
                  .hasNotFailed()
                  .hasSingleBean(Helper.class)
                  .doesNotHaveBean("validationTaskExecutor");
              var config = context.getBean(ConfigVault.class);
              assertThat(config.thumbnailLease()).isEqualTo(Duration.ofMinutes(5));
              assertThat(config.thumbnailConcurrency()).isEqualTo(2);
              var executor = context.getBean("thumbnailTaskExecutor", TaskExecutor.class);
              var virtual = new CompletableFuture<Boolean>();
              try (var capacity = executor.reserve()) {
                assertThat(capacity.size()).isEqualTo(2);
                try (var other = executor.reserve()) {
                  assertThat(other.size()).isZero();
                }
                capacity.execute(() -> virtual.complete(Thread.currentThread().isVirtual()));
              }
              assertThat(virtual.get(2, TimeUnit.SECONDS)).isTrue();
            });
  }

  @Test
  void enabledFlagRequiresSecretAndRejectsTimeoutExceedingLeaseMargin() {
    enabled()
        .withPropertyValues("vault.secret.imagekit-private-key=")
        .run(context -> assertThat(context).hasFailed());
    enabled()
        .withPropertyValues("bis.thumbnail.http-timeout=2m")
        .run(context -> assertThat(context).hasFailed());
    enabled()
        .withPropertyValues("bis.thumbnail.max-dimension=257")
        .run(context -> assertThat(context).hasFailed());
  }
}
