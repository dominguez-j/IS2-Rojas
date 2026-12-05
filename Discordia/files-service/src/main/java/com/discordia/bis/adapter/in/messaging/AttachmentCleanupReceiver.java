package com.discordia.bis.adapter.in.messaging;

import com.discordia.bis.adapter.service.AttachmentCleanupAdapterService;
import com.discordia.bis.application.model.valueObject.AttachmentClosureResult;
import com.discordia.bis.application.port.out.ContractVault;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.cleanup.enabled", havingValue = "true")
public final class AttachmentCleanupReceiver {
  private static final String LISTENER = "attachmentCleanupListenerFactory";
  private final JsonMapper json =
      JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
  private final AttachmentCleanupAdapterService cleanup;

  @RabbitListener(queues = ContractVault.ATTACHMENT_CLEANUP_WAKE_QUEUE, containerFactory = LISTENER)
  public void wake(Message message, Channel channel) throws IOException {
    handle(message, channel, Wake.class, wake -> cleanup.execute(wake.uploadId()));
  }

  @RabbitListener(
      queues = ContractVault.ATTACHMENT_CLEANUP_RESULT_QUEUE,
      containerFactory = LISTENER)
  public void result(Message message, Channel channel) throws IOException {
    handle(
        message,
        channel,
        Decision.class,
        decision -> cleanup.acceptClosure(decision.uploadId(), decision.result()));
  }

  private <T> void handle(Message message, Channel channel, Class<T> type, Consumer<T> action)
      throws IOException {
    long tag = message.getMessageProperties().getDeliveryTag();
    T payload;
    try {
      if (message.getBody().length > 65536)
        throw new IllegalArgumentException("Cleanup message is too large");
      payload = json.readValue(message.getBody(), type);
      if (payload == null) throw new IllegalArgumentException("Missing cleanup payload");
    } catch (RuntimeException invalid) {
      log.atWarn()
          .addKeyValue("error.code", "ATTACHMENT_CLEANUP_MESSAGE_INVALID")
          .log("Attachment cleanup message rejected");
      channel.basicReject(tag, false);
      return;
    }
    try {
      action.accept(payload);
    } catch (RuntimeException failure) {
      log.atWarn()
          .addKeyValue("error.code", "ATTACHMENT_CLEANUP_CONSUMPTION_FAILED")
          .addKeyValue("error.type", failure.getClass().getSimpleName())
          .log("Attachment cleanup left for durable recovery");
      channel.basicNack(tag, false, false);
      return;
    }
    channel.basicAck(tag, false);
  }

  private record Wake(@JsonProperty("upload_id") UUID uploadId) {
    private Wake {
      if (uploadId == null) throw new IllegalArgumentException("Missing upload ID");
    }
  }

  private record Decision(
      @JsonProperty("upload_id") UUID uploadId, AttachmentClosureResult result) {
    private Decision {
      if (uploadId == null || result == null)
        throw new IllegalArgumentException("Incomplete closure decision");
    }
  }
}
