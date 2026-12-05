package com.discordia.bis.configuration.deletion;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.discordia.bis.adapter.in.messaging.AvatarDeletionWorkReceiver;
import com.discordia.bis.adapter.in.messaging.EmojiDeletionWorkReceiver;
import com.discordia.bis.adapter.in.messaging.RabbitDeletionReceiver;
import com.discordia.bis.adapter.in.messaging.ReconciliationWorkReceiver;
import com.discordia.bis.adapter.out.scheduled.deletion.AvatarDeletionDispatchTrigger;
import com.discordia.bis.adapter.out.scheduled.deletion.EmojiDeletionDispatchTrigger;
import com.discordia.bis.adapter.out.scheduled.deletion.ReconciliationDispatchTrigger;
import com.discordia.bis.adapter.out.scheduled.validation.OutboxDispatchTrigger;
import com.discordia.bis.adapter.out.storage.GcsDeletionStorage;
import com.discordia.bis.adapter.service.ImageDeletionAdapterService;
import com.discordia.bis.adapter.service.OutboxPublicationAdapterService;
import com.discordia.bis.application.port.in.ImageDeletionApplicationService;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.DeletionStorage;
import com.discordia.bis.application.port.out.EventPublisher;
import com.discordia.bis.application.port.out.PeriodicScheduler;
import com.discordia.bis.application.port.out.TaskExecutor;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.result.PollingRegistrationResult;
import com.discordia.bis.application.service.ImageDeletionApplicationServiceImpl;
import com.discordia.bis.application.service.OutboxPublicationApplicationServiceImpl;
import com.discordia.bis.application.usecase.deletion.admitDeletion.AdmitDeletionUseCase;
import com.discordia.bis.application.usecase.deletion.claimDeletionTasks.ClaimDeletionTasksUseCase;
import com.discordia.bis.application.usecase.deletion.executeDeletion.ExecuteDeletionUseCase;
import com.discordia.bis.application.usecase.deletion.recoverDeletions.RecoverDeletionsUseCase;
import com.discordia.bis.application.usecase.outbox.claimPublicationTasks.ClaimPublicationTasksUseCase;
import com.discordia.bis.application.usecase.outbox.publishPendingEvent.PublishPendingEventUseCase;
import com.discordia.bis.configuration.outbox.OutboxConfiguration;
import com.google.cloud.storage.Storage;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.transaction.PlatformTransactionManager;

class DeletionConfigurationTest {
  @Test
  void eventFlagControlsReconciliationDispatchAndRecovery() {
    var service = mock(ImageDeletionAdapterService.class);
    when(service.startReconciliationRecovery()).thenReturn(new PollingRegistrationResult(() -> {}));
    var runner =
        new ApplicationContextRunner()
            .withUserConfiguration(ReconciliationDispatchConfiguration.class)
            .withPropertyValues("bis.deletion.enabled=true")
            .withBean(ImageDeletionAdapterService.class, () -> service)
            .withBean("deletionTaskExecutor", TaskExecutor.class, () -> mock(TaskExecutor.class));
    runner.run(
        context ->
            assertThat(context)
                .hasNotFailed()
                .doesNotHaveBean(ReconciliationWorkReceiver.class)
                .doesNotHaveBean(ReconciliationDispatchTrigger.class));
    runner
        .withPropertyValues("bis.deletion.reconciliation-event-dispatch=true")
        .run(
            context ->
                assertThat(context)
                    .hasSingleBean(ReconciliationWorkReceiver.class)
                    .hasSingleBean(ReconciliationDispatchTrigger.class));
    verify(service).startReconciliationRecovery();
  }

  @Test
  void avatarAndEmojiConsumersActivateIndependently() {
    var service = mock(ImageDeletionAdapterService.class);
    when(service.startAvatarDeletionRecovery()).thenReturn(new PollingRegistrationResult(() -> {}));
    when(service.startEmojiDeletionRecovery()).thenReturn(new PollingRegistrationResult(() -> {}));
    var modes =
        new ApplicationContextRunner()
            .withUserConfiguration(
                AvatarDeletionDispatchConfiguration.class, EmojiDeletionDispatchConfiguration.class)
            .withPropertyValues("bis.deletion.enabled=true")
            .withBean(ImageDeletionAdapterService.class, () -> service)
            .withBean("deletionTaskExecutor", TaskExecutor.class, () -> mock(TaskExecutor.class));
    modes.run(
        context ->
            assertThat(context)
                .hasNotFailed()
                .doesNotHaveBean(AvatarDeletionWorkReceiver.class)
                .doesNotHaveBean(EmojiDeletionWorkReceiver.class)
                .doesNotHaveBean(AvatarDeletionDispatchTrigger.class)
                .doesNotHaveBean(EmojiDeletionDispatchTrigger.class));
    modes
        .withPropertyValues("bis.deletion.avatar-event-dispatch=true")
        .run(
            context ->
                assertThat(context)
                    .hasSingleBean(AvatarDeletionWorkReceiver.class)
                    .hasSingleBean(AvatarDeletionDispatchTrigger.class)
                    .doesNotHaveBean(EmojiDeletionWorkReceiver.class)
                    .doesNotHaveBean(EmojiDeletionDispatchTrigger.class));
    modes
        .withPropertyValues("bis.deletion.emoji-event-dispatch=true")
        .run(
            context ->
                assertThat(context)
                    .hasSingleBean(EmojiDeletionWorkReceiver.class)
                    .hasSingleBean(EmojiDeletionDispatchTrigger.class)
                    .doesNotHaveBean(AvatarDeletionWorkReceiver.class)
                    .doesNotHaveBean(AvatarDeletionDispatchTrigger.class));
    verify(service).startAvatarDeletionRecovery();
    verify(service).startEmojiDeletionRecovery();
  }

  @Test
  void deletionCanRunWithoutPubSubOrValidationAndHasItsOwnQueue() {
    var tasks = mock(TaskRepository.class);
    when(tasks.claimTasksWithKind(anySet(), anyInt(), anyString(), any())).thenReturn(List.of());
    new ApplicationContextRunner()
        .withInitializer(
            context ->
                context
                    .getBeanFactory()
                    .setConversionService(ApplicationConversionService.getSharedInstance()))
        .withUserConfiguration(
            DeletionConfiguration.class,
            OutboxConfiguration.class,
            ImageDeletionApplicationServiceImpl.class,
            OutboxPublicationApplicationServiceImpl.class)
        .withPropertyValues(
            "bis.deletion.enabled=true",
            "bis.deletion.concurrency=2",
            "bis.deletion.lease=2m",
            "bis.validation.pending-bucket=pending-bucket",
            "bis.validation.validated-bucket=validated-bucket",
            "bis.validation.outbox-concurrency=2",
            "bis.validation.outbox-lease=2m",
            "bis.validation.confirm-timeout=10s")
        .withBean(Storage.class, () -> mock(Storage.class))
        .withBean(
            org.springframework.amqp.rabbit.connection.ConnectionFactory.class,
            () -> mock(org.springframework.amqp.rabbit.connection.ConnectionFactory.class))
        .withBean(TaskRepository.class, () -> tasks)
        .withBean(RabbitTemplate.class, () -> mock(RabbitTemplate.class))
        .withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class))
        .withBean(AdmitDeletionUseCase.class, () -> mock(AdmitDeletionUseCase.class))
        .withBean(ClaimDeletionTasksUseCase.class, () -> mock(ClaimDeletionTasksUseCase.class))
        .withBean(ExecuteDeletionUseCase.class, () -> mock(ExecuteDeletionUseCase.class))
        .withBean(RecoverDeletionsUseCase.class, () -> mock(RecoverDeletionsUseCase.class))
        .withBean(
            ClaimPublicationTasksUseCase.class, () -> mock(ClaimPublicationTasksUseCase.class))
        .withBean(PublishPendingEventUseCase.class, () -> mock(PublishPendingEventUseCase.class))
        .run(
            context -> {
              assertThat(context)
                  .hasNotFailed()
                  .hasSingleBean(ImageDeletionApplicationService.class)
                  .hasSingleBean(ImageDeletionAdapterService.class)
                  .hasSingleBean(DeletionStorage.class)
                  .hasSingleBean(EventPublisher.class)
                  .hasSingleBean(PeriodicScheduler.class)
                  .hasSingleBean(RabbitDeletionReceiver.class)
                  .doesNotHaveBean(OutboxDispatchTrigger.class);
              var consumerThread = new CompletableFuture<Thread>();
              context
                  .getBean("deletionConsumerExecutor", SimpleAsyncTaskExecutor.class)
                  .execute(() -> consumerThread.complete(Thread.currentThread()));
              assertThat(consumerThread)
                  .succeedsWithin(Duration.ofSeconds(5))
                  .satisfies(
                      thread -> {
                        assertThat(thread.isVirtual()).isTrue();
                        assertThat(thread.getName()).startsWith("bis-deletion-consumer-");
                      });
              var topology = context.getBean(Declarables.class);
              assertThat(topology.getDeclarablesByType(Queue.class))
                  .extracting(Queue::getName)
                  .containsExactly(
                      "bis.avatar.deletion.v3",
                      "bis.avatar.deletion.v3.dlq",
                      "bis.emoji.deletion.v1",
                      "bis.emoji.deletion.v1.dlq",
                      "bis.server-icon.deletion.v1",
                      "bis.server-icon.deletion.v1.dlq");
              assertThat(topology.getDeclarablesByType(Binding.class))
                  .extracting(Binding::getRoutingKey)
                  .contains(
                      "avatar.delete.v3",
                      "bis.avatar.deletion.v3.dlq",
                      "emoji.delete.v1",
                      "bis.emoji.deletion.v1.dlq",
                      "server-icon.delete.v1",
                      "bis.server-icon.deletion.v1.dlq");
              assertThat(topology.getDeclarablesByType(Binding.class))
                  .filteredOn(binding -> binding.getRoutingKey().equals("server-icon.delete.v1"))
                  .extracting(Binding::getExchange)
                  .containsExactly("server-icon.commands");
              assertThat(topology.getDeclarablesByType(Binding.class))
                  .filteredOn(binding -> binding.getRoutingKey().equals("emoji.delete.v1"))
                  .extracting(Binding::getExchange)
                  .containsExactly("emoji.commands");
            });
  }

  @Test
  void eventFlagControlsOutboxDispatchAndRecovery() {
    var service = mock(OutboxPublicationAdapterService.class);
    when(service.startRecovery()).thenReturn(new PollingRegistrationResult(() -> {}));

    var runner =
        new ApplicationContextRunner()
            .withUserConfiguration(OutboxDispatchTrigger.class)
            .withPropertyValues("bis.deletion.enabled=true")
            .withBean(OutboxPublicationAdapterService.class, () -> service)
            .withBean(ConfigVault.class, () -> mock(ConfigVault.class));
    runner.run(
        context -> assertThat(context).hasNotFailed().doesNotHaveBean(OutboxDispatchTrigger.class));
    runner
        .withPropertyValues("bis.validation.outbox-event-dispatch=true")
        .run(context -> assertThat(context).hasSingleBean(OutboxDispatchTrigger.class));
    verify(service).startRecovery();
  }

  @Test
  void disabledDeletionDoesNotCreateCloudOrBrokerConsumers() {
    new ApplicationContextRunner()
        .withInitializer(
            context ->
                context
                    .getBeanFactory()
                    .setConversionService(ApplicationConversionService.getSharedInstance()))
        .withUserConfiguration(
            DeletionConfiguration.class,
            OutboxConfiguration.class,
            GcsDeletionStorage.class,
            ImageDeletionApplicationServiceImpl.class,
            OutboxPublicationApplicationServiceImpl.class)
        .run(
            context ->
                assertThat(context)
                    .doesNotHaveBean(RabbitDeletionReceiver.class)
                    .doesNotHaveBean(OutboxDispatchTrigger.class));
  }

  @Test
  void rejectsInvalidCapacityOrLease() {
    assertThatThrownBy(() -> new DeletionProperties(0, Duration.ofMinutes(2)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new DeletionProperties(2, Duration.ofSeconds(1)))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
