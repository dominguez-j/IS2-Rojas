package com.discordia.bis.adapter.in.messaging;

import com.discordia.bis.adapter.service.ImageDeletionAdapterService;
import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.port.out.TaskExecutor;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Qualifier;

public final class ServerIconDeletionWorkReceiver extends BrokerTaskWorkReceiver {
  private static final String FACTORY = "deletionListenerContainerFactory";

  public ServerIconDeletionWorkReceiver(
      ImageDeletionAdapterService service,
      @Qualifier("deletionTaskExecutor") TaskExecutor executor) {
    super(BrokerTaskFlow.SERVER_ICON_DELETE, service::executeServerIconDeletion, executor);
  }

  @RabbitListener(
      queues = ContractVault.SERVER_ICON_DELETE_WORK_QUEUE,
      containerFactory = FACTORY,
      concurrency = "#{@configVault.deletionConcurrency().toString()}")
  public void receive(Message message, Channel channel) throws IOException {
    handleDelivery(message, channel);
  }

  @RabbitListener(
      queues = ContractVault.SERVER_ICON_DELETE_WORK_ALERT_QUEUE,
      containerFactory = FACTORY)
  public void observeDeadLetter(Message message, Channel channel) throws IOException {
    handleDeadLetter(message, channel);
  }
}
