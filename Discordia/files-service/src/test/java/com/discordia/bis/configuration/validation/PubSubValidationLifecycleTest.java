package com.discordia.bis.configuration.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.discordia.bis.adapter.factory.pubsub.SubscriberFactory;
import com.google.api.core.ApiService;
import com.google.cloud.pubsub.v1.MessageReceiver;
import com.google.cloud.pubsub.v1.Subscriber;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;

class PubSubValidationLifecycleTest {
  @Test
  void reportsSubscriberLossWithoutLeakingExternalFailureDetails() throws Exception {
    var factory = mock(SubscriberFactory.class);
    var subscriber = mock(Subscriber.class);
    when(factory.create(any())).thenReturn(subscriber);
    when(subscriber.startAsync()).thenReturn(subscriber);
    var lifecycle = new PubSubValidationLifecycle(factory, mock(MessageReceiver.class));
    var logger = (Logger) LoggerFactory.getLogger(PubSubValidationLifecycle.class);
    var logs = new ListAppender<ILoggingEvent>();
    logs.start();
    logger.addAppender(logs);
    try {
      lifecycle.start();
      var listener = ArgumentCaptor.forClass(ApiService.Listener.class);
      verify(subscriber).addListener(listener.capture(), any());
      listener
          .getValue()
          .failed(ApiService.State.RUNNING, new IllegalStateException("private-provider-details"));
      assertThat(logs.list)
          .hasSize(2)
          .allSatisfy(
              entry -> {
                assertThat(entry.getThrowableProxy()).isNull();
                assertThat(entry.getFormattedMessage()).doesNotContain("private-provider-details");
                assertThat(entry.getKeyValuePairs())
                    .allSatisfy(
                        pair ->
                            assertThat(String.valueOf(pair.value))
                                .doesNotContain("private-provider-details"));
              });
      assertThat(
              logs.list.stream()
                  .flatMap(entry -> entry.getKeyValuePairs().stream())
                  .filter(pair -> pair.key.equals("event.action"))
                  .map(pair -> pair.value))
          .containsExactly("pubsub.subscriber.started", "pubsub.subscriber.failed");
    } finally {
      logger.detachAppender(logs);
      logs.stop();
    }
  }
}
