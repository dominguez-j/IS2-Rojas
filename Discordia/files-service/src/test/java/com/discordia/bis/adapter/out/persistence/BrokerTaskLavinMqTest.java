package com.discordia.bis.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.discordia.bis.adapter.out.messaging.RabbitEventPublisher;
import com.discordia.bis.adapter.service.ImageDeletionAdapterService;
import com.discordia.bis.adapter.service.ImageValidationAdapterService;
import com.discordia.bis.adapter.service.ThumbnailAdapterService;
import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.port.out.TaskExecutor;
import com.discordia.bis.application.result.PollingRegistrationResult;
import com.discordia.bis.configuration.deletion.AvatarDeletionDispatchConfiguration;
import com.discordia.bis.configuration.deletion.EmojiDeletionDispatchConfiguration;
import com.discordia.bis.configuration.deletion.ReconciliationDispatchConfiguration;
import com.discordia.bis.configuration.deletion.ServerIconDeletionDispatchConfiguration;
import com.discordia.bis.configuration.thumbnail.ThumbnailDispatchConfiguration;
import com.discordia.bis.configuration.validation.ValidationDispatchConfiguration;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.GetResponse;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Exchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

@EnabledIfSystemProperty(named = "bis.test.lavinmq", matches = "true")
class BrokerTaskLavinMqTest {
  @ParameterizedTest
  @EnumSource(BrokerTaskFlow.class)
  void delaysPublicationAndRequeuesARejectedOrUnacknowledgedSignal(BrokerTaskFlow flow) {
    String container =
        PostgresFixture.command(
            "docker",
            "run",
            "--detach",
            "--rm",
            "--publish",
            "127.0.0.1::5672",
            "cloudamqp/lavinmq:2.11.0");
    assertThat(container).matches("[0-9a-f]{64}");
    try {
      String endpoint = PostgresFixture.command("docker", "port", container, "5672/tcp");
      assertThat(endpoint).matches("127\\.0\\.0\\.1:[0-9]+");
      int port = Integer.parseInt(endpoint.substring(endpoint.indexOf(':') + 1));
      runner(flow)
          .run(
              context -> {
                assertThat(context).hasNotFailed();
                checkBroker(port, context.getBean(Declarables.class), flow);
              });
    } finally {
      PostgresFixture.command("docker", "rm", "--force", container);
    }
  }

  private ApplicationContextRunner runner(BrokerTaskFlow flow) {
    var registration = new PollingRegistrationResult(() -> {});
    var runner = new ApplicationContextRunner();
    if (flow == BrokerTaskFlow.RECONCILE) {
      var deletion = mock(ImageDeletionAdapterService.class);
      when(deletion.startReconciliationRecovery()).thenReturn(registration);
      return runner
          .withUserConfiguration(ReconciliationDispatchConfiguration.class)
          .withPropertyValues(
              "bis.deletion.enabled=true", "bis.deletion.reconciliation-event-dispatch=true")
          .withBean(ImageDeletionAdapterService.class, () -> deletion)
          .withBean("deletionTaskExecutor", TaskExecutor.class, () -> mock(TaskExecutor.class));
    }
    if (flow == BrokerTaskFlow.AVATAR_DELETE) {
      var deletion = mock(ImageDeletionAdapterService.class);
      when(deletion.startAvatarDeletionRecovery()).thenReturn(registration);
      return runner
          .withUserConfiguration(AvatarDeletionDispatchConfiguration.class)
          .withPropertyValues(
              "bis.deletion.enabled=true", "bis.deletion.avatar-event-dispatch=true")
          .withBean(ImageDeletionAdapterService.class, () -> deletion)
          .withBean("deletionTaskExecutor", TaskExecutor.class, () -> mock(TaskExecutor.class));
    }
    if (flow == BrokerTaskFlow.EMOJI_DELETE) {
      var deletion = mock(ImageDeletionAdapterService.class);
      when(deletion.startEmojiDeletionRecovery()).thenReturn(registration);
      return runner
          .withUserConfiguration(EmojiDeletionDispatchConfiguration.class)
          .withPropertyValues("bis.deletion.enabled=true", "bis.deletion.emoji-event-dispatch=true")
          .withBean(ImageDeletionAdapterService.class, () -> deletion)
          .withBean("deletionTaskExecutor", TaskExecutor.class, () -> mock(TaskExecutor.class));
    }
    if (flow == BrokerTaskFlow.SERVER_ICON_DELETE) {
      var deletion = mock(ImageDeletionAdapterService.class);
      when(deletion.startServerIconDeletionRecovery()).thenReturn(registration);
      return runner
          .withUserConfiguration(ServerIconDeletionDispatchConfiguration.class)
          .withPropertyValues(
              "bis.deletion.enabled=true", "bis.deletion.server-icon-event-dispatch=true")
          .withBean(ImageDeletionAdapterService.class, () -> deletion)
          .withBean("deletionTaskExecutor", TaskExecutor.class, () -> mock(TaskExecutor.class));
    }
    if (flow == BrokerTaskFlow.GENERATE_THUMBNAIL) {
      var thumbnail = mock(ThumbnailAdapterService.class);
      when(thumbnail.startThumbnailRecovery()).thenReturn(registration);
      return runner
          .withUserConfiguration(ThumbnailDispatchConfiguration.class)
          .withPropertyValues("bis.thumbnail.enabled=true", "bis.thumbnail.event-dispatch=true")
          .withBean(ConnectionFactory.class, () -> mock(ConnectionFactory.class))
          .withBean(ThumbnailAdapterService.class, () -> thumbnail)
          .withBean("thumbnailTaskExecutor", TaskExecutor.class, () -> mock(TaskExecutor.class));
    }
    var validation = mock(ImageValidationAdapterService.class);
    when(validation.startValidationRecovery()).thenReturn(registration);
    return runner
        .withUserConfiguration(ValidationDispatchConfiguration.class)
        .withPropertyValues("bis.validation.enabled=true", "bis.validation.event-dispatch=true")
        .withBean(ConnectionFactory.class, () -> mock(ConnectionFactory.class))
        .withBean(ImageValidationAdapterService.class, () -> validation)
        .withBean("validationTaskExecutor", TaskExecutor.class, () -> mock(TaskExecutor.class));
  }

  private void checkBroker(int port, Declarables topology, BrokerTaskFlow flow) throws Exception {
    var nativeFactory = new com.rabbitmq.client.ConnectionFactory();
    nativeFactory.setHost("127.0.0.1");
    nativeFactory.setPort(port);
    await()
        .atMost(Duration.ofSeconds(15))
        .ignoreExceptions()
        .until(
            () -> {
              try (var ignored = nativeFactory.newConnection()) {
                return true;
              }
            });
    var springFactory = new CachingConnectionFactory(nativeFactory);
    springFactory.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED);
    springFactory.setPublisherReturns(true);
    try (var connection = nativeFactory.newConnection()) {
      var admin = new RabbitAdmin(springFactory);
      topology.getDeclarablesByType(Exchange.class).forEach(admin::declareExchange);
      topology.getDeclarablesByType(Queue.class).forEach(admin::declareQueue);
      topology.getDeclarablesByType(Binding.class).forEach(admin::declareBinding);
      var template = new RabbitTemplate(springFactory);
      template.setMandatory(true);
      var publisher = new RabbitEventPublisher(template, Duration.ofSeconds(5));
      UUID taskId = UUID.randomUUID();
      String queue =
          switch (flow) {
            case AVATAR_DELETE -> ContractVault.AVATAR_DELETE_WORK_QUEUE;
            case EMOJI_DELETE -> ContractVault.EMOJI_DELETE_WORK_QUEUE;
            case SERVER_ICON_DELETE -> ContractVault.SERVER_ICON_DELETE_WORK_QUEUE;
            case RECONCILE -> ContractVault.RECONCILE_WORK_QUEUE;
            case VALIDATE_IMAGE -> ContractVault.VALIDATION_WORK_QUEUE;
            case GENERATE_THUMBNAIL -> ContractVault.THUMBNAIL_WORK_QUEUE;
          };
      String dlq = queue + ".dlq";
      String observer = queue + ".dead-observer";
      try (var channel = connection.createChannel()) {
        publisher.publishTaskSignal(flow, taskId, Duration.ofMillis(1500));
        assertThat(channel.basicGet(queue, false)).isNull();
        var first = get(channel, queue);
        assertThat(first.getProps().getMessageId()).isEqualTo(taskId.toString());
        channel.basicNack(first.getEnvelope().getDeliveryTag(), false, true);
        assertThat(channel.basicGet(queue, false)).isNull();
        var second = get(channel, queue);
        assertThat(second.getEnvelope().isRedeliver()).isTrue();
      }
      try (var channel = connection.createChannel()) {
        var third = get(channel, queue);
        assertThat(third.getEnvelope().isRedeliver()).isTrue();
        assertThat(third.getProps().getMessageId()).isEqualTo(taskId.toString());
        channel.basicAck(third.getEnvelope().getDeliveryTag(), false);
      }
      publisher.publishTaskSignal(flow, taskId, Duration.ZERO);
      for (int delivery = 0; delivery <= 20; delivery++) {
        try (var channel = connection.createChannel()) {
          var message = get(channel, queue);
          assertThat(message.getProps().getMessageId()).isEqualTo(taskId.toString());
        }
      }
      try (var channel = connection.createChannel()) {
        var dead = get(channel, dlq);
        var alert = get(channel, observer);
        assertThat(dead.getProps().getMessageId()).isEqualTo(taskId.toString());
        assertThat(alert.getProps().getHeaders().get("x-first-death-reason").toString())
            .isEqualTo("delivery_limit");
      }
    } finally {
      springFactory.destroy();
    }
  }

  private GetResponse get(Channel channel, String queue) {
    return await()
        .atMost(Duration.ofSeconds(8))
        .until(() -> channel.basicGet(queue, false), response -> response != null);
  }
}
