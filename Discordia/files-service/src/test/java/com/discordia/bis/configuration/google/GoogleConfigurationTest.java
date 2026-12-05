package com.discordia.bis.configuration.google;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.bis.adapter.factory.pubsub.SubscriberFactory;
import com.discordia.bis.adapter.factory.pubsub.SubscriberFactoryImpl;
import com.discordia.bis.support.TestVaults;
import com.google.api.gax.grpc.InstantiatingGrpcChannelProvider;
import com.google.cloud.storage.HttpStorageOptions;
import com.google.cloud.storage.Storage;
import io.grpc.okhttp.OkHttpChannelBuilder;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class GoogleConfigurationTest {
  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withInitializer(
              context ->
                  context
                      .getBeanFactory()
                      .setConversionService(ApplicationConversionService.getSharedInstance()))
          .withUserConfiguration(PubSubConfiguration.class, StorageConfiguration.class);

  @Test
  void cloudClientsAreDisabledByDefault() {
    runner.run(
        context -> {
          assertThat(context).doesNotHaveBean(SubscriberFactory.class);
          assertThat(context).doesNotHaveBean(Storage.class);
        });
  }

  @Test
  void subscriptionIsRequiredWhenEnabled() {
    runner
        .withPropertyValues(
            "bis.google.pubsub.enabled=true",
            "bis.google.pubsub.concurrency=8",
            "bis.google.pubsub.max-outstanding-bytes=40000000",
            "bis.google.pubsub.max-ack-extension=30m")
        .run(context -> assertThat(context).hasFailed());
  }

  @Test
  void createsFactoryWithBoundedFlowControlWithoutStartingOrAcknowledging() {
    runner
        .withPropertyValues(
            "bis.google.pubsub.enabled=true",
            "bis.google.pubsub.subscription=projects/test/subscriptions/bis",
            "bis.google.pubsub.concurrency=8",
            "bis.google.pubsub.max-outstanding-bytes=40000000",
            "bis.google.pubsub.max-ack-extension=30m")
        .run(
            context -> {
              assertThat(context).hasNotFailed().hasSingleBean(SubscriberFactory.class);
              var subscriber =
                  context
                      .getBean(SubscriberFactory.class)
                      .create(
                          (message, consumer) -> {
                            throw new AssertionError("No receiver execution during bootstrap");
                          });
              assertThat(subscriber.state().name()).isEqualTo("NEW");
              assertThat(subscriber.getFlowControlSettings().getMaxOutstandingElementCount())
                  .isEqualTo(8L);
              assertThat(subscriber.getFlowControlSettings().getMaxOutstandingRequestBytes())
                  .isEqualTo(40000000L);
              subscriber.stopAsync().awaitTerminated();
            });
  }

  @Test
  void gaxUsesAuditedOkHttpTransportWithoutNetty() throws Exception {
    assertThat(
            InstantiatingGrpcChannelProvider.newBuilder()
                .setEndpoint("pubsub.googleapis.com:443")
                .build()
                .createDecoratedChannelBuilder())
        .isInstanceOf(OkHttpChannelBuilder.class);
  }

  @Test
  void storageUsesHttpAndCanBeClosedWithoutCloudCalls() throws Exception {
    try (var storage = new StorageConfiguration().storage()) {
      assertThat(storage.getOptions()).isInstanceOf(HttpStorageOptions.class);
    }
  }

  @Test
  void rejectsUnsafeAckPeriodAndNullReceiver() {
    assertThatThrownBy(
            () ->
                new PubSubProperties(
                    "projects/test/subscriptions/bis", 8, 40_000_000L, Duration.ofSeconds(59)))
        .isInstanceOf(IllegalArgumentException.class);
    var properties =
        new PubSubProperties(
            "projects/test/subscriptions/bis", 8, 40_000_000L, Duration.ofMinutes(30));
    assertThatThrownBy(
            () -> new SubscriberFactoryImpl(TestVaults.config("pending", "validated")).create(null))
        .isInstanceOf(com.discordia.bis.adapter.exception.InvalidSubscriberReceiver.class);
  }
}
