package com.discordia.bis.adapter.in.messaging;

import com.discordia.bis.adapter.out.logging.PubSubDiagnosticLog;
import com.discordia.bis.adapter.service.ImageValidationAdapterService;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.ValidationProgress;
import com.discordia.bis.application.policy.MessageIdentityPolicy;
import com.google.cloud.pubsub.v1.AckReplyConsumer;
import com.google.cloud.pubsub.v1.MessageReceiver;
import com.google.pubsub.v1.PubsubMessage;
import java.util.Base64;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component("pubSubValidationReceiver")
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class PubSubValidationReceiver implements MessageReceiver {
  private final GcsEventDecoder decoder;
  private final ImageValidationAdapterService service;

  @Override
  public void receiveMessage(PubsubMessage message, AckReplyConsumer consumer) {
    PubSubDiagnosticLog.received(message);
    try {
      ValidationProgress progress;
      try {
        var command = decoder.decode(message);
        command.ifPresent(service::admit);
        progress = ValidationProgress.TERMINAL;
      } catch (IllegalArgumentException | MessageConflict invalid) {
        service.recordMalformed(
            message.getMessageId(),
            MessageIdentityPolicy.fingerprint(
                Base64.getEncoder().encodeToString(message.toByteArray())));
        PubSubDiagnosticLog.malformedRecorded(message, invalid);
        progress = ValidationProgress.TERMINAL;
      }
      if (progress == ValidationProgress.TERMINAL) {
        consumer.ack();
      } else {
        consumer.nack();
      }
      PubSubDiagnosticLog.replyRequested(message, progress);
    } catch (RuntimeException failure) {
      PubSubDiagnosticLog.unrecorded(message, failure);
      consumer.nack();
      PubSubDiagnosticLog.replyRequested(message, ValidationProgress.RETRY);
    }
  }
}
