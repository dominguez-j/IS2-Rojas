package com.discordia.user.configuration.secrets;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

import com.discordia.user.configuration.RabbitConfiguration;
import com.discordia.user.configuration.avatar.AvatarMessagingConfiguration;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.amqp.autoconfigure.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class SecretVaultConfigurationTest {
  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withUserConfiguration(SecretVaultConfiguration.class)
          .withPropertyValues(
              "gcs.pending-bucket=test-pending",
              "gcs.validated-bucket=test-valid",
              "gcs.signer-service-account=signer@example.iam.gserviceaccount.com");

  @Test
  void centralizesDefaultsAndRequiredStorageConfiguration() {
    runner.run(
        context -> {
          assertThat(context)
              .hasNotFailed()
              .hasSingleBean(AvatarConfigVault.class)
              .hasSingleBean(RabbitSecretVault.class);
          var avatar = context.getBean(AvatarConfigVault.class);
          assertThat(avatar.pendingBucket()).isEqualTo("test-pending");
          assertThat(avatar.validatedBucket()).isEqualTo("test-valid");
          assertThat(avatar.signerServiceAccount())
              .isEqualTo("signer@example.iam.gserviceaccount.com");
          assertThat(avatar.confirmationGrace()).isEqualTo(Duration.ofHours(24));
          assertThat(avatar.eventsExchange()).isEqualTo("avatar.events");
          assertThat(avatar.commandsExchange()).isEqualTo("avatar.commands");
          assertThat(avatar.deadLetterExchange()).isEqualTo("avatar.dlx");
          assertThat(avatar.validationQueue()).isEqualTo("users.avatar.validation.v1");
          assertThat(avatar.validationRoutingKey()).isEqualTo("avatar.validated.v1");
          assertThat(avatar.cleanupRoutingKey()).isEqualTo("avatar.delete.v3");
          assertThat(avatar.defaultFallbackColor()).isEqualTo("#5865F2");
          assertThat(avatar.listenerEnabled()).isTrue();
          assertThat(avatar.expirationEnabled()).isTrue();
          assertThat(avatar.expirationPollMs()).isEqualTo(60000);
          assertThat(avatar.deletionQueue()).isEqualTo("users.avatar.deletion.v2");
          assertThat(avatar.deletionRoutingKey()).isEqualTo("avatar.deleted.v2");
          assertThat(avatar.deletionRetryInterval()).isEqualTo(Duration.ofHours(24));
          assertThat(avatar.deletionPollMs()).isEqualTo(60000);
          assertThat(avatar.deletionRetryEnabled()).isTrue();
          assertThat(avatar.thumbnailEnabled()).isFalse();
          var rabbit = context.getBean(RabbitSecretVault.class);
          assertThat(rabbit.outboxExchange()).isEqualTo("notifications.commands");
          assertThat(rabbit.outboxPollIntervalMs()).isEqualTo(1000);
        });
  }

  @Test
  void emptyOptionalYamlValuesUseProviderDefaults() {
    runner
        .withPropertyValues(
            "avatar.events-exchange=",
            "avatar.listener-enabled=",
            "avatar.expiration-enabled=",
            "avatar.expiration-poll-ms=",
            "avatar.confirmation-grace=",
            "avatar.thumbnail-enabled=",
            "outbox.exchange=",
            "outbox.poll-interval-ms=")
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              var avatar = context.getBean(AvatarConfigVault.class);
              assertThat(avatar.eventsExchange()).isEqualTo("avatar.events");
              assertThat(avatar.listenerEnabled()).isTrue();
              assertThat(avatar.expirationEnabled()).isTrue();
              assertThat(avatar.expirationPollMs()).isEqualTo(60000);
              assertThat(avatar.confirmationGrace()).isEqualTo(Duration.ofHours(24));
              assertThat(avatar.thumbnailEnabled()).isFalse();
              assertThat(context.getBean(RabbitSecretVault.class).outboxExchange())
                  .isEqualTo("notifications.commands");
              assertThat(context.getBean(RabbitSecretVault.class).outboxPollIntervalMs())
                  .isEqualTo(1000);
            });
  }

  @Test
  void customizesProvidersAndTopologyFromTheSameValues() {
    runner
        .withUserConfiguration(AvatarMessagingConfiguration.class, RabbitConfiguration.class)
        .withBean(
            SimpleRabbitListenerContainerFactoryConfigurer.class,
            () -> mock(SimpleRabbitListenerContainerFactoryConfigurer.class))
        .withBean(ConnectionFactory.class, () -> mock(ConnectionFactory.class))
        .withPropertyValues(
            "avatar.default-fallback-color=#123456",
            "avatar.confirmation-grace=PT2H",
            "avatar.expiration-poll-ms=1250",
            "avatar.listener-enabled=false",
            "avatar.expiration-enabled=false",
            "avatar.events-exchange=custom.events",
            "avatar.commands-exchange=custom.commands",
            "avatar.dead-letter-exchange=custom.dlx",
            "avatar.validation-queue=custom.validation",
            "avatar.validation-routing-key=custom.validated",
            "avatar.cleanup-routing-key=custom.delete",
            "avatar.deletion-queue=custom.deletion",
            "avatar.deletion-routing-key=custom.deleted",
            "avatar.deletion-retry-interval=PT12H",
            "avatar.deletion-poll-ms=2000",
            "avatar.deletion-retry-enabled=false",
            "avatar.thumbnail-enabled=true",
            "outbox.exchange=custom.notifications",
            "outbox.poll-interval-ms=2500")
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              var avatar = context.getBean(AvatarConfigVault.class);
              assertThat(avatar.confirmationGrace()).isEqualTo(Duration.ofHours(2));
              assertThat(avatar.defaultFallbackColor()).isEqualTo("#123456");
              assertThat(avatar.expirationPollMs()).isEqualTo(1250);
              assertThat(avatar.listenerEnabled()).isFalse();
              assertThat(avatar.expirationEnabled()).isFalse();
              assertThat(avatar.cleanupRoutingKey()).isEqualTo("custom.delete");
              assertThat(avatar.deletionRetryInterval()).isEqualTo(Duration.ofHours(12));
              assertThat(avatar.deletionPollMs()).isEqualTo(2000);
              assertThat(avatar.deletionRetryEnabled()).isFalse();
              assertThat(avatar.thumbnailEnabled()).isTrue();
              assertThat(context.getBean("avatarDeletionQueue", Queue.class).getName())
                  .isEqualTo("custom.deletion");
              assertThat(context.getBean("avatarDeletionBinding", Binding.class).getRoutingKey())
                  .isEqualTo("custom.deleted");
              assertThat(context.getBean("avatarDeletionDeadLetterQueue", Queue.class).getName())
                  .isEqualTo("custom.deletion.dlq");
              assertThat(context.getBean("avatarEventsExchange", TopicExchange.class).getName())
                  .isEqualTo("custom.events");
              assertThat(context.getBean("avatarCommandsExchange", TopicExchange.class).getName())
                  .isEqualTo("custom.commands");
              assertThat(context.getBean("avatarDeadLetterExchange", TopicExchange.class).getName())
                  .isEqualTo("custom.dlx");
              assertThat(context.getBean("avatarValidationQueue", Queue.class).getName())
                  .isEqualTo("custom.validation");
              assertThat(context.getBean("avatarValidationQueue", Queue.class).getArguments())
                  .containsEntry("x-dead-letter-exchange", "custom.dlx")
                  .containsEntry("x-dead-letter-routing-key", "custom.validation.failed");
              assertThat(context.getBean("avatarValidationBinding", Binding.class).getRoutingKey())
                  .isEqualTo("custom.validated");
              assertThat(context.getBean("avatarValidationDeadLetterQueue", Queue.class).getName())
                  .isEqualTo("custom.validation.dlq");
              assertThat(context.getBean("avatarDeadLetterBinding", Binding.class).getRoutingKey())
                  .isEqualTo("custom.validation.failed");
              assertThat(context.getBean("notificationsExchange", TopicExchange.class).getName())
                  .isEqualTo("custom.notifications");
              assertThat(context.getBean(RabbitSecretVault.class).outboxPollIntervalMs())
                  .isEqualTo(2500);
            });
  }

  @Test
  void rejectsNonPositiveRuntimeIntervalsAndGrace() {
    runner
        .withPropertyValues(
            "avatar.expiration-poll-ms=0",
            "avatar.confirmation-grace=PT0S",
            "avatar.deletion-retry-interval=PT0S",
            "avatar.deletion-poll-ms=-1",
            "outbox.poll-interval-ms=-1")
        .run(
            context -> {
              var avatar = context.getBean(AvatarConfigVault.class);
              assertThatThrownBy(avatar::expirationPollMs)
                  .isInstanceOf(IllegalArgumentException.class);
              assertThatThrownBy(avatar::confirmationGrace)
                  .isInstanceOf(IllegalArgumentException.class);
              assertThatThrownBy(avatar::deletionRetryInterval)
                  .isInstanceOf(IllegalArgumentException.class);
              assertThatThrownBy(avatar::deletionPollMs)
                  .isInstanceOf(IllegalArgumentException.class);
              assertThatThrownBy(context.getBean(RabbitSecretVault.class)::outboxPollIntervalMs)
                  .isInstanceOf(IllegalArgumentException.class);
            });
  }
}
