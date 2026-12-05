package com.discordia.bis.adapter.in.messaging;

import com.discordia.bis.adapter.exception.MalformedGcsEvent;
import com.discordia.bis.adapter.service.MessageUploadAdapterService;
import com.google.cloud.pubsub.v1.AckReplyConsumer;
import com.google.cloud.pubsub.v1.MessageReceiver;
import com.google.pubsub.v1.PubsubMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.confirmation.enabled", havingValue = "true")
public final class PubSubMessageUploadReceiver implements MessageReceiver {
  private final MessageUploadEventDecoder decoder;
  private final MessageUploadAdapterService service;

  @Override
  public void receiveMessage(PubsubMessage message, AckReplyConsumer consumer) {
    try {
      decoder
          .decode(message)
          .ifPresent(
              event -> {
                var result = service.confirm(event);
                var entry =
                    switch (result) {
                      case CONFIRMED -> log.atInfo();
                      case CONFLICT -> log.atWarn();
                      default -> log.atDebug();
                    };
                entry
                    .addKeyValue("event.action", "message.upload.finalization")
                    .addKeyValue("event.outcome", result.name())
                    .addKeyValue("generation", event.object().generation())
                    .log("Attachment finalization evaluated");
              });
    } catch (MalformedGcsEvent failure) {
      log.atWarn()
          .addKeyValue("event.action", "message.upload.finalization")
          .addKeyValue("error.code", "INVALID_ATTACHMENT_EVENT")
          .log("Ignoring invalid attachment notification");
    } catch (RuntimeException failure) {
      log.atWarn()
          .addKeyValue("event.action", "message.upload.finalization")
          .addKeyValue("error.code", "ATTACHMENT_CONFIRMATION_UNRECORDED")
          .addKeyValue("error.type", failure.getClass().getSimpleName())
          .log("Attachment finalization could not be recorded; requesting redelivery");
      consumer.nack();
      return;
    }
    consumer.ack();
  }
}
