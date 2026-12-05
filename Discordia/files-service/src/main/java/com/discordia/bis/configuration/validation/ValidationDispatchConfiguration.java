package com.discordia.bis.configuration.validation;

import com.discordia.bis.adapter.in.messaging.ValidationWorkReceiver;
import com.discordia.bis.adapter.out.scheduled.validation.ValidationDispatchTrigger;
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
@ConditionalOnExpression(
    "${bis.validation.enabled:false} && ${bis.validation.event-dispatch:false}")
@Import({ValidationWorkReceiver.class, ValidationDispatchTrigger.class})
public class ValidationDispatchConfiguration {
  @Bean
  Declarables validationWorkTopology() {
    return BrokerTaskTopology.declare(
        ContractVault.VALIDATION_WORK_EXCHANGE,
        ContractVault.VALIDATION_WORK_QUEUE,
        ContractVault.VALIDATION_WORK_ROUTE,
        ContractVault.VALIDATION_WORK_DLX,
        ContractVault.VALIDATION_WORK_DLQ,
        ContractVault.VALIDATION_WORK_ALERT_QUEUE);
  }

  @Bean(destroyMethod = "close")
  SimpleAsyncTaskExecutor validationWorkConsumerExecutor() {
    var executor = new SimpleAsyncTaskExecutor("bis-validation-work-consumer-");
    executor.setVirtualThreads(true);
    executor.setTaskTerminationTimeout(15000);
    return executor;
  }

  @Bean
  SimpleRabbitListenerContainerFactory validationWorkListenerFactory(
      ConnectionFactory connection,
      @Qualifier("validationWorkConsumerExecutor") SimpleAsyncTaskExecutor executor) {
    var factory = new SimpleRabbitListenerContainerFactory();
    factory.setConnectionFactory(connection);
    factory.setTaskExecutor(executor);
    factory.setAcknowledgeMode(AcknowledgeMode.MANUAL);
    factory.setPrefetchCount(1);
    factory.setRecoveryBackOff(new FixedBackOff(10000, FixedBackOff.UNLIMITED_ATTEMPTS));
    return factory;
  }
}
