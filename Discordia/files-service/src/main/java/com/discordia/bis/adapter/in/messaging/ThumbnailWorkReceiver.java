package com.discordia.bis.adapter.in.messaging;

import com.discordia.bis.adapter.service.ThumbnailAdapterService;
import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.port.out.TaskExecutor;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Qualifier;

public final class ThumbnailWorkReceiver extends BrokerTaskWorkReceiver {
  private static final String FACTORY = "thumbnailWorkListenerFactory";

  public ThumbnailWorkReceiver(
      ThumbnailAdapterService service, @Qualifier("thumbnailTaskExecutor") TaskExecutor executor) {
    super(BrokerTaskFlow.GENERATE_THUMBNAIL, service::executeThumbnail, executor);
  }

  @RabbitListener(
      queues = ContractVault.THUMBNAIL_WORK_QUEUE,
      containerFactory = FACTORY,
      concurrency = "#{@configVault.thumbnailConcurrency().toString()}")
  public void receive(Message message, Channel channel) throws IOException {
    handleDelivery(message, channel);
  }

  @RabbitListener(queues = ContractVault.THUMBNAIL_WORK_ALERT_QUEUE, containerFactory = FACTORY)
  public void observeDeadLetter(Message message, Channel channel) throws IOException {
    handleDeadLetter(message, channel);
  }
}
