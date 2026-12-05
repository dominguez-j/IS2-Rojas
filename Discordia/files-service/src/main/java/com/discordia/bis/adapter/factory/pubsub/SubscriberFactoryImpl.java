package com.discordia.bis.adapter.factory.pubsub;

import com.discordia.bis.adapter.exception.InvalidSubscriberReceiver;
import com.discordia.bis.adapter.exception.UnexpectedPubSubTransport;
import com.discordia.bis.application.port.out.ConfigVault;
import com.google.api.gax.batching.FlowControlSettings;
import com.google.api.gax.core.InstantiatingExecutorProvider;
import com.google.api.gax.grpc.InstantiatingGrpcChannelProvider;
import com.google.cloud.pubsub.v1.MessageReceiver;
import com.google.cloud.pubsub.v1.Subscriber;
import io.grpc.okhttp.OkHttpChannelBuilder;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnExpression(
    "${bis.google.pubsub.enabled:false} || ${bis.message-upload.confirmation.enabled:false}")
public final class SubscriberFactoryImpl implements SubscriberFactory {
  private final ConfigVault config;

  @Override
  public Subscriber create(MessageReceiver receiver) {
    return create(config.pubSubSubscription(), receiver);
  }

  @Override
  public Subscriber create(String subscription, MessageReceiver receiver) {
    if (receiver == null) throw new InvalidSubscriberReceiver();
    var transport =
        InstantiatingGrpcChannelProvider.newBuilder()
            .setEndpoint("pubsub.googleapis.com:443")
            .setChannelConfigurator(
                builder -> {
                  if (!(builder instanceof OkHttpChannelBuilder)) {
                    throw new UnexpectedPubSubTransport();
                  }
                  return builder;
                })
            .build();
    return Subscriber.newBuilder(subscription, receiver)
        .setChannelProvider(transport)
        .setParallelPullCount(1)
        .setExecutorProvider(callbackExecutorProvider())
        .setFlowControlSettings(
            FlowControlSettings.newBuilder()
                .setMaxOutstandingElementCount((long) config.pubSubConcurrency())
                .setMaxOutstandingRequestBytes(config.pubSubMaxOutstandingBytes())
                .build())
        .setMaxAckExtensionPeriodDuration(config.pubSubMaxAckExtension())
        .setMinDurationPerAckExtensionDuration(Duration.ofSeconds(30))
        .setMaxDurationPerAckExtensionDuration(Duration.ofSeconds(60))
        .build();
  }

  InstantiatingExecutorProvider callbackExecutorProvider() {
    return InstantiatingExecutorProvider.newBuilder()
        .setThreadFactory(Thread.ofVirtual().name("bis-pubsub-consumer-", 0).factory())
        .setExecutorThreadCount(config.pubSubConcurrency())
        .build();
  }
}
