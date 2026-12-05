package com.discordia.bis.adapter.in.messaging;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.discordia.bis.adapter.service.AttachmentCleanupAdapterService;
import com.discordia.bis.application.model.valueObject.AttachmentClosureResult;
import com.rabbitmq.client.Channel;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

class AttachmentCleanupReceiverTest {
  private final AttachmentCleanupAdapterService cleanup =
      mock(AttachmentCleanupAdapterService.class);
  private final AttachmentCleanupReceiver receiver = new AttachmentCleanupReceiver(cleanup);
  private final Channel channel = mock(Channel.class);

  @Test
  void acknowledgesAClosureAfterApplyingTheDecision() throws Exception {
    var id = UUID.randomUUID();
    receiver.result(message("{\"upload_id\":\"" + id + "\",\"result\":\"CLOSED\"}"), channel);
    var order = inOrder(cleanup, channel);
    order.verify(cleanup).acceptClosure(id, AttachmentClosureResult.CLOSED);
    order.verify(channel).basicAck(7, false);
  }

  @Test
  void rejectsUnknownDecisionsAndLeavesTechnicalFailuresForRecovery() throws Exception {
    var id = UUID.randomUUID();
    receiver.result(message("{\"upload_id\":\"" + id + "\",\"result\":\"OTHER\"}"), channel);
    verify(channel).basicReject(7, false);
    verifyNoInteractions(cleanup);
    doThrow(new IllegalStateException()).when(cleanup).execute(id);
    receiver.wake(message("{\"upload_id\":\"" + id + "\"}"), channel);
    verify(channel).basicNack(7, false, false);
  }

  private static Message message(String body) {
    var properties = new MessageProperties();
    properties.setDeliveryTag(7);
    return new Message(body.getBytes(StandardCharsets.UTF_8), properties);
  }
}
