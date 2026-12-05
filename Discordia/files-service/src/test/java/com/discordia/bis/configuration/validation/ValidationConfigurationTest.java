package com.discordia.bis.configuration.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.bis.adapter.factory.pubsub.SubscriberFactory;
import com.discordia.bis.adapter.in.messaging.ValidationWorkReceiver;
import com.discordia.bis.adapter.out.scheduled.validation.ValidationDispatchTrigger;
import com.discordia.bis.adapter.service.ImageValidationAdapterService;
import com.discordia.bis.application.port.in.ImageValidationApplicationService;
import com.discordia.bis.application.port.out.TaskExecutor;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.result.PollingRegistrationResult;
import com.discordia.bis.application.service.ImageValidationApplicationServiceImpl;
import com.discordia.bis.application.service.OutboxPublicationApplicationServiceImpl;
import com.discordia.bis.application.usecase.outbox.claimPublicationTasks.ClaimPublicationTasksUseCase;
import com.discordia.bis.application.usecase.outbox.publishPendingEvent.PublishPendingEventUseCase;
import com.discordia.bis.application.usecase.validation.admitValidation.AdmitValidationUseCase;
import com.discordia.bis.application.usecase.validation.recordMalformedEvent.RecordMalformedEventUseCase;
import com.discordia.bis.application.usecase.validation.validateImage.ValidateImageUseCase;
import com.google.cloud.pubsub.v1.MessageReceiver;
import com.google.cloud.pubsub.v1.Subscriber;
import com.google.cloud.storage.Storage;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.transaction.PlatformTransactionManager;

class ValidationConfigurationTest {
  @Test
  void eventFlagControlsValidationDispatchAndRecovery() {
    var service = mock(ImageValidationAdapterService.class);
    when(service.startValidationRecovery()).thenReturn(new PollingRegistrationResult(() -> {}));
    var runner =
        new ApplicationContextRunner()
            .withUserConfiguration(ValidationDispatchConfiguration.class)
            .withPropertyValues("bis.validation.enabled=true")
            .withBean(ImageValidationAdapterService.class, () -> service)
            .withBean("validationTaskExecutor", TaskExecutor.class, () -> mock(TaskExecutor.class))
            .withBean(ConnectionFactory.class, () -> mock(ConnectionFactory.class));
    runner.run(
        context ->
            assertThat(context)
                .doesNotHaveBean(ValidationDispatchTrigger.class)
                .doesNotHaveBean(ValidationWorkReceiver.class));
    runner
        .withPropertyValues("bis.validation.event-dispatch=true")
        .run(
            context ->
                assertThat(context)
                    .hasSingleBean(ValidationDispatchTrigger.class)
                    .hasSingleBean(ValidationWorkReceiver.class));
    verify(service).startValidationRecovery();
  }

  @Test
  void disabledFlowHasNoReceiverPublisherOrPoller() {
    new ApplicationContextRunner()
        .withInitializer(
            context ->
                context
                    .getBeanFactory()
                    .setConversionService(ApplicationConversionService.getSharedInstance()))
        .withUserConfiguration(
            ValidationConfiguration.class,
            ImageValidationApplicationServiceImpl.class,
            OutboxPublicationApplicationServiceImpl.class)
        .run(
            context ->
                assertThat(context).doesNotHaveBean(ImageValidationApplicationService.class));
  }

  @Test
  void enabledFlowWiresRequiredDependenciesAndManagesSubscriberLifecycle() {
    var factory = mock(SubscriberFactory.class);
    var subscriber = mock(Subscriber.class);
    when(factory.create(any())).thenReturn(subscriber);
    when(subscriber.startAsync()).thenReturn(subscriber);
    when(subscriber.stopAsync()).thenReturn(subscriber);
    when(subscriber.isRunning()).thenReturn(true);
    var tasks = mock(TaskRepository.class);
    when(tasks.claimTasksWithKind(anySet(), anyInt(), anyString(), any())).thenReturn(List.of());
    var rabbit = mock(RabbitTemplate.class);
    new ApplicationContextRunner()
        .withInitializer(
            context ->
                context
                    .getBeanFactory()
                    .setConversionService(ApplicationConversionService.getSharedInstance()))
        .withUserConfiguration(
            ValidationConfiguration.class,
            ImageValidationApplicationServiceImpl.class,
            OutboxPublicationApplicationServiceImpl.class)
        .withPropertyValues(
            "bis.validation.enabled=true",
            "bis.validation.pending-bucket=pending-bucket",
            "bis.validation.validated-bucket=validated-bucket",
            "bis.validation.outbox-concurrency=2",
            "bis.validation.outbox-lease=2m",
            "bis.validation.confirm-timeout=10s")
        .withBean(Storage.class, () -> mock(Storage.class))
        .withBean(SubscriberFactory.class, () -> factory)
        .withBean(TaskRepository.class, () -> tasks)
        .withBean(RabbitTemplate.class, () -> rabbit)
        .withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class))
        .withBean(AdmitValidationUseCase.class, () -> mock(AdmitValidationUseCase.class))
        .withBean(ValidateImageUseCase.class, () -> mock(ValidateImageUseCase.class))
        .withBean(RecordMalformedEventUseCase.class, () -> mock(RecordMalformedEventUseCase.class))
        .withBean(
            ClaimPublicationTasksUseCase.class, () -> mock(ClaimPublicationTasksUseCase.class))
        .withBean(PublishPendingEventUseCase.class, () -> mock(PublishPendingEventUseCase.class))
        .run(
            context -> {
              assertThat(context)
                  .hasNotFailed()
                  .hasSingleBean(ImageValidationApplicationService.class);
              assertThat(context.getBean(PubSubValidationLifecycle.class).isRunning()).isTrue();
              verify(rabbit).setMandatory(true);
            });
    verify(subscriber).startAsync();
    verify(subscriber).stopAsync();
  }

  @Test
  void refusesSameBucketsOrLeaseTooShortToRecordBrokerConfirmation() {
    assertThatThrownBy(
            () ->
                new ValidationProperties(
                    "same", "same", 2, Duration.ofMinutes(2), Duration.ofSeconds(10)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                new ValidationProperties(
                    "pending", "validated", 2, Duration.ofSeconds(10), Duration.ofSeconds(10)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void subscriberStartupFailureDoesNotLeaveALiveLifecycle() {
    var factory = mock(SubscriberFactory.class);
    var subscriber = mock(Subscriber.class);
    when(factory.create(any())).thenReturn(subscriber);
    when(subscriber.startAsync()).thenThrow(new IllegalStateException("failed startup"));
    var lifecycle = new PubSubValidationLifecycle(factory, mock(MessageReceiver.class));
    assertThatThrownBy(lifecycle::start).isInstanceOf(IllegalStateException.class);
    assertThat(lifecycle.isRunning()).isFalse();
    verify(subscriber).stopAsync();
    lifecycle.stop();
  }
}
