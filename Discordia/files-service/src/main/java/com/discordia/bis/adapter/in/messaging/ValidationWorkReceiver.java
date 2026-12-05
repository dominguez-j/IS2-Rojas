package com.discordia.bis.adapter.in.messaging;

import com.discordia.bis.adapter.service.ImageValidationAdapterService;
import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.port.out.TaskExecutor;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Qualifier;

public final class ValidationWorkReceiver extends BrokerTaskWorkReceiver {
  private static final String FACTORY = "validationWorkListenerFactory";

  public ValidationWorkReceiver(
      ImageValidationAdapterService service,
      @Qualifier("validationTaskExecutor") TaskExecutor executor) {
    super(BrokerTaskFlow.VALIDATE_IMAGE, service::executeValidation, executor);
  }

  @RabbitListener(
      queues = ContractVault.VALIDATION_WORK_QUEUE,
      containerFactory = FACTORY,
      concurrency = "#{@configVault.validationConcurrency().toString()}")
  public void receive(Message message, Channel channel) throws IOException {
    handleDelivery(message, channel);
  }

  @RabbitListener(queues = ContractVault.VALIDATION_WORK_ALERT_QUEUE, containerFactory = FACTORY)
  public void observeDeadLetter(Message message, Channel channel) throws IOException {
    handleDeadLetter(message, channel);
  }
}
