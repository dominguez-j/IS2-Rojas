package com.discordia.bis.adapter.in.messaging;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.discordia.bis.adapter.service.MessageUploadAdapterService;
import com.discordia.bis.application.port.out.ContractVault;
import com.rabbitmq.client.Channel;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

class AttachmentConfirmationReplayReceiverTest {
  private final UUID id = UUID.randomUUID();
  private final MessageUploadAdapterService service = mock(MessageUploadAdapterService.class);
  private final AttachmentConfirmationReplayReceiver receiver =
      new AttachmentConfirmationReplayReceiver(service);
  private final Channel channel = mock(Channel.class);

  @Test
  void acknowledgesAfterTheReplayReturns() throws Exception {
    receiver.receive(message(id, false), channel);

    var order = inOrder(service, channel);
    order.verify(service).replay(id);
    order.verify(channel).basicAck(11, false);
  }

  @Test
  void rejectsARequestWithInconsistentIdentityBeforeCallingTheApplication() throws Exception {
    receiver.receive(message(UUID.randomUUID(), false), channel);

    verifyNoInteractions(service);
    verify(channel).basicReject(11, false);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void requeuesATechnicalFailureOnlyOnTheFirstDelivery(boolean redelivered) throws Exception {
    doThrow(new IllegalStateException("reply not confirmed")).when(service).replay(id);

    receiver.receive(message(id, redelivered), channel);

    verify(channel).basicNack(11, false, !redelivered);
    verify(channel, never()).basicAck(11, false);
  }

  private Message message(UUID messageId, boolean redelivered) {
    var properties = new MessageProperties();
    properties.setMessageId(messageId.toString());
    properties.setDeliveryTag(11L);
    properties.setRedelivered(redelivered);
    var body =
        "{\"event_type\":\"%s\",\"upload_id\":\"%s\"}"
            .formatted(ContractVault.ATTACHMENT_REPLAY_REQUEST_EVENT, id);
    return new Message(body.getBytes(StandardCharsets.UTF_8), properties);
  }
}
