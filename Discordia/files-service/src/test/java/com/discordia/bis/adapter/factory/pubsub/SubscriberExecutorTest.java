package com.discordia.bis.adapter.factory.pubsub;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.bis.support.TestVaults;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class SubscriberExecutorTest {
  @Test
  void receptionRunsOnVirtualThreadsAndExecutorBelongsToSubscriber() throws Exception {
    var provider =
        new SubscriberFactoryImpl(TestVaults.config("pending", "validated"))
            .callbackExecutorProvider();
    assertThat(provider.shouldAutoClose()).isTrue();
    var executor = provider.getExecutor();
    try {
      var thread = executor.submit(Thread::currentThread).get(5, TimeUnit.SECONDS);
      assertThat(thread.isVirtual()).isTrue();
      assertThat(thread.getName()).startsWith("bis-pubsub-consumer-");
    } finally {
      executor.shutdownNow();
    }
  }
}
