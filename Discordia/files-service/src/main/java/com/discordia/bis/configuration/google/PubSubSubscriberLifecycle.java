package com.discordia.bis.configuration.google;

import com.discordia.bis.adapter.exception.SubscriberStartFailure;
import com.discordia.bis.adapter.exception.SubscriberStopFailure;
import com.discordia.bis.adapter.out.logging.FailureDiagnostics;
import com.google.api.core.ApiService;
import com.google.cloud.pubsub.v1.Subscriber;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

@RequiredArgsConstructor
public abstract class PubSubSubscriberLifecycle implements SmartLifecycle {
  private final Supplier<Subscriber> subscriberFactory;
  private final String workflow;
  private final Logger log = LoggerFactory.getLogger(getClass());
  private Optional<Subscriber> subscriber = Optional.empty();

  @Override
  public synchronized void start() {
    if (subscriber.isPresent()) return;
    var created = subscriberFactory.get();
    created.addListener(
        new ApiService.Listener() {
          @Override
          public void failed(ApiService.State from, Throwable failure) {
            var entry =
                log.atError()
                    .addKeyValue("event.action", "pubsub.subscriber.failed")
                    .addKeyValue("labels.workflow", workflow)
                    .addKeyValue("error.code", "PUBSUB_SUBSCRIBER_FAILED")
                    .addKeyValue("error.type", failure.getClass().getSimpleName())
                    .addKeyValue("subscriber_previous_state", from.name());
            FailureDiagnostics.describe(failure).forEach(entry::addKeyValue);
            entry.log(
                "Pub/Sub subscriber stopped receiving; inspect RPC status, credentials and subscription access");
          }
        },
        Runnable::run);
    try {
      created.startAsync().awaitRunning(30, TimeUnit.SECONDS);
      subscriber = Optional.of(created);
      log.atInfo()
          .addKeyValue("event.action", "pubsub.subscriber.started")
          .addKeyValue("labels.workflow", workflow)
          .log("Pub/Sub subscriber running");
    } catch (Exception failure) {
      created.stopAsync();
      var entry =
          log.atError()
              .addKeyValue("event.action", "pubsub.subscriber.start_failed")
              .addKeyValue("labels.workflow", workflow)
              .addKeyValue("error.type", failure.getClass().getSimpleName())
              .addKeyValue("error.code", "PUBSUB_SUBSCRIBER_START_FAILED");
      FailureDiagnostics.describe(failure).forEach(entry::addKeyValue);
      entry.log("Pub/Sub subscriber could not start within its deadline; worker startup will fail");
      throw new SubscriberStartFailure(failure);
    }
  }

  @Override
  public synchronized void stop() {
    var previous = subscriber;
    subscriber = Optional.empty();
    previous.ifPresent(
        value -> {
          try {
            value.stopAsync().awaitTerminated(30, TimeUnit.SECONDS);
            log.atInfo()
                .addKeyValue("event.action", "pubsub.subscriber.stopped")
                .addKeyValue("labels.workflow", workflow)
                .log("Pub/Sub subscriber stopped");
          } catch (Exception failure) {
            throw new SubscriberStopFailure(failure);
          }
        });
  }

  @Override
  public synchronized boolean isRunning() {
    return subscriber.map(Subscriber::isRunning).orElse(false);
  }
}
