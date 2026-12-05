package com.discordia.bis.adapter.in.messaging;

import com.discordia.bis.adapter.out.logging.FailureDiagnostics;
import com.discordia.bis.adapter.service.ImageDeletionAdapterService;
import com.discordia.bis.application.exception.InvalidDeletionRequest;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.DeletionContract;
import com.discordia.bis.application.port.out.ContractVault;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Slf4j
@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public final class RabbitDeletionReceiver {
  private final DeletionMessageDecoder decoder;
  private final ImageDeletionAdapterService service;

  @RabbitListener(
      queues = ContractVault.DELETION_QUEUE,
      containerFactory = "deletionListenerContainerFactory",
      ackMode = "MANUAL",
      autoStartup = "true",
      concurrency = "#{@configVault.deletionListenerConcurrency().toString()}")
  public void receive(Message message, Channel channel) throws IOException {
    admit(message, channel, DeletionContract.AVATAR);
  }

  /** Bajas de emojis: misma admisión y mismo ACK que las de avatares, con su propio contrato. */
  @RabbitListener(
      queues = ContractVault.EMOJI_DELETION_QUEUE,
      containerFactory = "deletionListenerContainerFactory",
      ackMode = "MANUAL",
      autoStartup = "true",
      concurrency = "#{@configVault.deletionListenerConcurrency().toString()}")
  public void receiveEmoji(Message message, Channel channel) throws IOException {
    admit(message, channel, DeletionContract.EMOJI);
  }

  /** Bajas de íconos de servidor: misma admisión y mismo ACK, con su propio contrato. */
  @RabbitListener(
      queues = ContractVault.SERVER_ICON_DELETION_QUEUE,
      containerFactory = "deletionListenerContainerFactory",
      ackMode = "MANUAL",
      autoStartup = "true",
      concurrency = "#{@configVault.deletionListenerConcurrency().toString()}")
  public void receiveServerIcon(Message message, Channel channel) throws IOException {
    admit(message, channel, DeletionContract.SERVER_ICON);
  }

  private void admit(Message message, Channel channel, DeletionContract contract)
      throws IOException {
    long tag = message.getMessageProperties().getDeliveryTag();
    try {
      service.admit(decoder.decode(message.getBody(), contract));
    } catch (InvalidDeletionRequest | MessageConflict invalid) {
      var entry =
          log.atWarn()
              .addKeyValue("event.action", "deletion.rejected")
              .addKeyValue("error.code", "DELETION_REQUEST_INVALID")
              .addKeyValue("error.type", invalid.getClass().getSimpleName())
              .addKeyValue("event.outcome", "rejected");
      FailureDiagnostics.describe(invalid).forEach(entry::addKeyValue);
      entry.log("Deletion request rejected without requeue; inspect contract or identity conflict");
      channel.basicReject(tag, false);
      return;
    } catch (RuntimeException failure) {
      var entry =
          log.atWarn()
              .addKeyValue("event.action", "deletion.admit")
              .addKeyValue("error.code", "DELETION_ADMISSION_FAILED")
              .addKeyValue("error.type", failure.getClass().getSimpleName())
              .addKeyValue("event.outcome", "retry");
      FailureDiagnostics.describe(failure).forEach(entry::addKeyValue);
      entry.log("Deletion admission could not commit; requesting broker redelivery");
      channel.basicNack(tag, false, true);
      channel.abort();
      return;
    }
    channel.basicAck(tag, false);
  }
}
