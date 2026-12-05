package com.discordia.bis.configuration.deletion;

import com.discordia.bis.adapter.in.messaging.DeletionMessageDecoder;
import com.discordia.bis.adapter.in.messaging.RabbitDeletionReceiver;
import com.discordia.bis.adapter.out.storage.GcsDeletionStorage;
import com.discordia.bis.adapter.service.ImageDeletionAdapterServiceImpl;
import com.discordia.bis.application.model.valueObject.DeletionContract;
import com.discordia.bis.configuration.vault.VaultConfiguration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.util.backoff.FixedBackOff;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
@Import({
  VaultConfiguration.class,
  GcsDeletionStorage.class,
  ImageDeletionAdapterServiceImpl.class,
  DeletionMessageDecoder.class,
  AvatarDeletionDispatchConfiguration.class,
  EmojiDeletionDispatchConfiguration.class,
  ServerIconDeletionDispatchConfiguration.class,
  ReconciliationDispatchConfiguration.class,
  RabbitDeletionReceiver.class
})
public class DeletionConfiguration {
  @Bean(destroyMethod = "close")
  SimpleAsyncTaskExecutor deletionConsumerExecutor() {
    var executor = new SimpleAsyncTaskExecutor("bis-deletion-consumer-");
    executor.setVirtualThreads(true);
    executor.setTaskTerminationTimeout(15000);
    return executor;
  }

  @Bean
  SimpleRabbitListenerContainerFactory deletionListenerContainerFactory(
      ConnectionFactory connection,
      @Qualifier("deletionConsumerExecutor") SimpleAsyncTaskExecutor executor) {
    var factory = new SimpleRabbitListenerContainerFactory();
    factory.setConnectionFactory(connection);
    factory.setTaskExecutor(executor);
    factory.setAcknowledgeMode(AcknowledgeMode.MANUAL);
    factory.setPrefetchCount(1);
    factory.setRecoveryBackOff(new FixedBackOff(10000, FixedBackOff.UNLIMITED_ATTEMPTS));
    return factory;
  }

  /** Topología de bajas de cada contrato: exchange de comandos, cola, DLX y DLQ propias de BIS. */
  @Bean
  Declarables deletionTopology() {
    var declarables = new ArrayList<Declarable>();
    for (var contract : DeletionContract.values()) {
      var commands = new TopicExchange(contract.getCommandsExchange(), true, false);
      var dlx = new TopicExchange(contract.getDeadLetterExchange(), true, false);
      var queue =
          QueueBuilder.durable(contract.getQueue())
              .deadLetterExchange(contract.getDeadLetterExchange())
              .deadLetterRoutingKey(contract.getDeadLetterRoutingKey())
              .build();
      var dead = QueueBuilder.durable(contract.getDeadLetterQueue()).build();
      declarables.addAll(
          List.of(
              commands,
              dlx,
              queue,
              dead,
              BindingBuilder.bind(queue).to(commands).with(contract.getRequestedRoutingKey()),
              BindingBuilder.bind(dead).to(dlx).with(contract.getDeadLetterRoutingKey())));
    }
    return new Declarables(declarables);
  }
}
