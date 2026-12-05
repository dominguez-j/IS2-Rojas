package com.discordia.bis.configuration.messageUpload;

import com.discordia.bis.adapter.factory.pubsub.SubscriberFactory;
import com.discordia.bis.adapter.in.messaging.PubSubMessageUploadReceiver;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.configuration.google.PubSubSubscriberLifecycle;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "bis.message-upload.confirmation.enabled", havingValue = "true")
public final class PubSubMessageUploadLifecycle extends PubSubSubscriberLifecycle {
  public PubSubMessageUploadLifecycle(
      SubscriberFactory factory, PubSubMessageUploadReceiver receiver, ConfigVault config) {
    super(() -> factory.create(config.messageUploadSubscription(), receiver), "MESSAGE_UPLOAD");
  }
}
