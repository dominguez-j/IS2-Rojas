package com.discordia.bis.adapter.in.messaging;

import com.discordia.bis.adapter.service.MessageUploadAdapterService;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.ContractVault;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnExpression(ConfigVault.ATTACHMENT_REPLAY_ENABLED)
public final class AttachmentConfirmationReplayReceiver {
  private final MessageUploadAdapterService service;
  private final JsonMapper json =
      JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();

  @RabbitListener(
      queues = ContractVault.ATTACHMENT_REPLAY_QUEUE,
      containerFactory = "attachmentReplayListenerFactory")
  public void receive(Message message, Channel channel) throws IOException {
    var properties = message.getMessageProperties();
    long tag = properties.getDeliveryTag();
    UUID uploadId;
    try {
      uploadId = decode(message);
    } catch (RuntimeException invalid) {
      log.atWarn()
          .addKeyValue("error.code", "ATTACHMENT_REPLAY_INVALID")
          .log("Attachment confirmation replay rejected");
      channel.basicReject(tag, false);
      return;
    }
    try {
      service.replay(uploadId);
    } catch (RuntimeException failure) {
      log.atWarn()
          .addKeyValue("error.code", "ATTACHMENT_REPLAY_FAILED")
          .addKeyValue("upload_id", uploadId)
          .addKeyValue("error.type", failure.getClass().getSimpleName())
          .log("Attachment confirmation replay did not finish");
      channel.basicNack(tag, false, !Boolean.TRUE.equals(properties.getRedelivered()));
      return;
    }
    channel.basicAck(tag, false);
  }

  private UUID decode(Message message) {
    if (message.getBody().length > 65536)
      throw new IllegalArgumentException("Attachment replay payload is too large");
    var payload = json.readTree(message.getBody());
    var eventType = payload.path("event_type");
    var id = payload.path("upload_id");
    if (!payload.isObject()
        || payload.size() != 2
        || !eventType.isString()
        || !ContractVault.ATTACHMENT_REPLAY_REQUEST_EVENT.equals(eventType.asString())
        || !id.isString()) {
      throw new IllegalArgumentException("Invalid attachment replay contract");
    }
    var uploadId = UUID.fromString(id.asString());
    if (!uploadId.toString().equals(id.asString())
        || !id.asString().equals(message.getMessageProperties().getMessageId())) {
      throw new IllegalArgumentException("Invalid attachment replay identity");
    }
    return uploadId;
  }
}
