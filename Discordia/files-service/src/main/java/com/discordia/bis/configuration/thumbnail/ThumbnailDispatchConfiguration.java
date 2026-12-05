package com.discordia.bis.configuration.thumbnail;

import com.discordia.bis.adapter.in.messaging.ThumbnailWorkReceiver;
import com.discordia.bis.adapter.out.scheduled.thumbnail.ThumbnailDispatchTrigger;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.configuration.task.BrokerTaskTopology;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.util.backoff.FixedBackOff;

@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression("${bis.thumbnail.enabled:false} && ${bis.thumbnail.event-dispatch:false}")
@Import({ThumbnailWorkReceiver.class, ThumbnailDispatchTrigger.class})
public class ThumbnailDispatchConfiguration {
  @Bean
  Declarables thumbnailWorkTopology() {
    return BrokerTaskTopology.declare(
        ContractVault.THUMBNAIL_WORK_EXCHANGE,
        ContractVault.THUMBNAIL_WORK_QUEUE,
        ContractVault.THUMBNAIL_WORK_ROUTE,
        ContractVault.THUMBNAIL_WORK_DLX,
        ContractVault.THUMBNAIL_WORK_DLQ,
        ContractVault.THUMBNAIL_WORK_ALERT_QUEUE);
  }

  @Bean(destroyMethod = "close")
  SimpleAsyncTaskExecutor thumbnailWorkConsumerExecutor() {
    var executor = new SimpleAsyncTaskExecutor("bis-thumbnail-work-consumer-");
    executor.setVirtualThreads(true);
    executor.setTaskTerminationTimeout(15000);
    return executor;
  }

  @Bean
  SimpleRabbitListenerContainerFactory thumbnailWorkListenerFactory(
      ConnectionFactory connection,
      @Qualifier("thumbnailWorkConsumerExecutor") SimpleAsyncTaskExecutor executor) {
    var factory = new SimpleRabbitListenerContainerFactory();
    factory.setConnectionFactory(connection);
    factory.setTaskExecutor(executor);
    factory.setAcknowledgeMode(AcknowledgeMode.MANUAL);
    factory.setPrefetchCount(1);
    factory.setRecoveryBackOff(new FixedBackOff(10000, FixedBackOff.UNLIMITED_ATTEMPTS));
    return factory;
  }
}
