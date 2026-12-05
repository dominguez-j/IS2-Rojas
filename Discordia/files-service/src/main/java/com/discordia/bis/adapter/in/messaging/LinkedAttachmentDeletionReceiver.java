package com.discordia.bis.adapter.in.messaging;

import com.discordia.bis.adapter.service.AttachmentCleanupAdapterService;
import com.discordia.bis.application.model.valueObject.LinkedAttachmentDeletion;
import com.discordia.bis.application.port.out.ContractVault;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.util.Objects;
import java.util.UUID;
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
@ConditionalOnProperty(name = "bis.message-upload.linked-deletion.enabled", havingValue = "true")
public final class LinkedAttachmentDeletionReceiver {
  private final JsonMapper json =
      JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
  private final AttachmentCleanupAdapterService service;

  @RabbitListener(
      queues = ContractVault.LINKED_ATTACHMENT_DELETION_QUEUE,
      containerFactory = "attachmentCleanupListenerFactory")
  public void receive(Message message, Channel channel) throws IOException {
    long tag = message.getMessageProperties().getDeliveryTag();
    LinkedAttachmentDeletion command;
    try {
      if (message.getBody().length > 65536)
        throw new IllegalArgumentException("Attachment deletion is too large");
      command = Objects.requireNonNull(json.readValue(message.getBody(), Payload.class)).command();
    } catch (RuntimeException invalid) {
      log.atWarn()
          .addKeyValue("error.code", "LINKED_ATTACHMENT_DELETION_INVALID")
          .log("Attachment deletion rejected");
      channel.basicReject(tag, false);
      return;
    }
    try {
      service.admitDeletion(command);
    } catch (RuntimeException failure) {
      log.atWarn()
          .addKeyValue("error.code", "LINKED_ATTACHMENT_DELETION_ADMISSION_FAILED")
          .addKeyValue("deletion_id", command.deletionId())
          .addKeyValue("error.type", failure.getClass().getSimpleName())
          .log("Attachment deletion remains recoverable in Messaging");
      channel.basicNack(tag, false, false);
      return;
    }
    channel.basicAck(tag, false);
  }

  private record Payload(
      @JsonProperty("deletion_id") UUID deletionId,
      @JsonProperty("upload_id") UUID uploadId,
      @JsonProperty("message_id") UUID messageId,
      @JsonProperty("actor_id") String actorId,
      @JsonProperty("scope_type") String scopeType,
      @JsonProperty("scope_id") UUID scopeId) {
    LinkedAttachmentDeletion command() {
      return new LinkedAttachmentDeletion(
          deletionId, uploadId, messageId, actorId, scopeType, scopeId);
    }
  }
}
