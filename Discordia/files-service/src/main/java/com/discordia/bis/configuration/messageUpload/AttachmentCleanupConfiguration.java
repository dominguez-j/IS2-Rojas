package com.discordia.bis.configuration.messageUpload;

import com.discordia.bis.application.port.out.ContractVault;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.SimpleAsyncTaskExecutor;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "bis.message-upload.cleanup.enabled", havingValue = "true")
class AttachmentCleanupConfiguration {
  @Bean
  Declarables attachmentCleanupTopology() {
    var exchange =
        new DirectExchange(ContractVault.ATTACHMENT_CLEANUP_DELAYED_EXCHANGE, true, false);
    exchange.setDelayed(true);
    var queue = QueueBuilder.durable(ContractVault.ATTACHMENT_CLEANUP_WAKE_QUEUE).build();
    var decisions = new DirectExchange(ContractVault.ATTACHMENT_CLEANUP_EXCHANGE, true, false);
    var results = QueueBuilder.durable(ContractVault.ATTACHMENT_CLEANUP_RESULT_QUEUE).build();
    return new Declarables(
        exchange,
        queue,
        decisions,
        results,
        BindingBuilder.bind(results)
            .to(decisions)
            .with(ContractVault.ATTACHMENT_CLEANUP_RESULT_ROUTE),
        BindingBuilder.bind(queue).to(exchange).with(ContractVault.ATTACHMENT_CLEANUP_WAKE_ROUTE));
  }

  @Bean(destroyMethod = "close")
  SimpleAsyncTaskExecutor attachmentCleanupConsumerExecutor() {
    var executor = new SimpleAsyncTaskExecutor("bis-attachment-cleanup-consumer-");
    executor.setVirtualThreads(true);
    executor.setTaskTerminationTimeout(15000);
    return executor;
  }

  @Bean
  @ConditionalOnProperty(name = "bis.message-upload.linked-deletion.enabled", havingValue = "true")
  Declarables linkedAttachmentDeletionTopology() {
    var exchange =
        new DirectExchange(ContractVault.LINKED_ATTACHMENT_DELETION_EXCHANGE, true, false);
    var queue = QueueBuilder.durable(ContractVault.LINKED_ATTACHMENT_DELETION_QUEUE).build();
    return new Declarables(
        exchange,
        queue,
        BindingBuilder.bind(queue)
            .to(exchange)
            .with(ContractVault.LINKED_ATTACHMENT_DELETION_REQUEST));
  }

  @Bean
  SimpleRabbitListenerContainerFactory attachmentCleanupListenerFactory(
      ConnectionFactory connection,
      @Qualifier("attachmentCleanupConsumerExecutor") SimpleAsyncTaskExecutor executor) {
    var factory = new SimpleRabbitListenerContainerFactory();
    factory.setConnectionFactory(connection);
    factory.setTaskExecutor(executor);
    factory.setAcknowledgeMode(AcknowledgeMode.MANUAL);
    factory.setPrefetchCount(1);
    return factory;
  }
}
