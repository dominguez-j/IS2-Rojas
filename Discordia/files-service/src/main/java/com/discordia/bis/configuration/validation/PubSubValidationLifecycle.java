package com.discordia.bis.configuration.validation;

import com.discordia.bis.adapter.factory.pubsub.SubscriberFactory;
import com.discordia.bis.configuration.google.PubSubSubscriberLifecycle;
import com.google.cloud.pubsub.v1.MessageReceiver;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class PubSubValidationLifecycle extends PubSubSubscriberLifecycle {
  public PubSubValidationLifecycle(
      SubscriberFactory factory, @Qualifier("pubSubValidationReceiver") MessageReceiver receiver) {
    super(() -> factory.create(receiver), "VALIDATION");
  }
}
