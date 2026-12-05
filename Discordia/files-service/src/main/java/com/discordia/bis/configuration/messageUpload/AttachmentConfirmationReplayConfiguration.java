package com.discordia.bis.configuration.messageUpload;

import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.ContractVault;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.SimpleAsyncTaskExecutor;

@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression(ConfigVault.ATTACHMENT_REPLAY_ENABLED)
class AttachmentConfirmationReplayConfiguration {
  @Bean
  Declarables attachmentConfirmationReplayTopology() {
    var requests = new DirectExchange(ContractVault.ATTACHMENT_REPLAY_EXCHANGE, true, false);
    var input =
        QueueBuilder.durable(ContractVault.ATTACHMENT_REPLAY_QUEUE)
            .deadLetterExchange("")
            .deadLetterRoutingKey(ContractVault.ATTACHMENT_REPLAY_DLQ)
            .build();
    return new Declarables(
        requests,
        input,
        QueueBuilder.durable(ContractVault.ATTACHMENT_REPLAY_DLQ).build(),
        BindingBuilder.bind(input)
            .to(requests)
            .with(ContractVault.ATTACHMENT_REPLAY_REQUEST_ROUTE));
  }

  @Bean(destroyMethod = "close")
  SimpleAsyncTaskExecutor attachmentReplayConsumerExecutor() {
    var executor = new SimpleAsyncTaskExecutor("bis-attachment-replay-consumer-");
    executor.setVirtualThreads(true);
    executor.setTaskTerminationTimeout(15000);
    return executor;
  }

  @Bean
  SimpleRabbitListenerContainerFactory attachmentReplayListenerFactory(
      ConnectionFactory connection,
      @Qualifier("attachmentReplayConsumerExecutor") SimpleAsyncTaskExecutor executor) {
    var factory = new SimpleRabbitListenerContainerFactory();
    factory.setConnectionFactory(connection);
    factory.setTaskExecutor(executor);
    factory.setAcknowledgeMode(AcknowledgeMode.MANUAL);
    factory.setPrefetchCount(1);
    return factory;
  }
}
