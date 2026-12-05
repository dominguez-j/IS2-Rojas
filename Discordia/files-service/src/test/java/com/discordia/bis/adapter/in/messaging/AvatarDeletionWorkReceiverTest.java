package com.discordia.bis.adapter.in.messaging;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.discordia.bis.adapter.service.ImageDeletionAdapterService;
import com.discordia.bis.application.port.out.TaskExecutor;
import com.rabbitmq.client.Channel;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

class AvatarDeletionWorkReceiverTest {
  private final ImageDeletionAdapterService service = mock(ImageDeletionAdapterService.class);
  private final TaskExecutor executor = mock(TaskExecutor.class);
  private final TaskExecutor.Capacity capacity = mock(TaskExecutor.Capacity.class);
  private final Channel channel = mock(Channel.class);
  private final AvatarDeletionWorkReceiver receiver =
      new AvatarDeletionWorkReceiver(service, executor);
  private final UUID id = UUID.randomUUID();

  @Test
  void acknowledgesOnlyAfterExecutionOrConfirmedDeferral() throws Exception {
    available();
    receiver.receive(signal(), channel);
    var order = inOrder(service, channel);
    order.verify(service).executeAvatarDeletion(id);
    order.verify(channel).basicAck(1, false);
  }

  @Test
  void requeuesWhenTheSuccessorCannotBeConfirmed() throws Exception {
    available();
    doThrow(new IllegalStateException()).when(service).executeAvatarDeletion(id);
    receiver.receive(signal(), channel);
    verify(channel).basicNack(1, false, true);
    verifyNoMoreInteractions(channel);
  }

  @Test
  void saturationRequestsBrokerBackoffWithoutStartingExecution() throws Exception {
    when(executor.reserve()).thenReturn(capacity);
    receiver.receive(signal(), channel);
    verifyNoInteractions(service);
    verify(channel).basicNack(1, false, true);
  }

  @Test
  void rejectsSignalsWithInconsistentIdentity() throws Exception {
    var message = signal();
    message.getMessageProperties().setMessageId(UUID.randomUUID().toString());
    receiver.receive(message, channel);
    verifyNoInteractions(service, executor);
    verify(channel).basicReject(1, false);
  }

  private Message signal() {
    var properties = new MessageProperties();
    properties.setDeliveryTag(1);
    properties.setMessageId(id.toString());
    return new Message(
        ("{\"task_id\":\"" + id + "\"}").getBytes(StandardCharsets.UTF_8), properties);
  }

  private void available() {
    when(executor.reserve()).thenReturn(capacity);
    when(capacity.size()).thenReturn(1);
    doAnswer(
            call -> {
              call.getArgument(0, Runnable.class).run();
              return null;
            })
        .when(capacity)
        .execute(any());
  }
}
