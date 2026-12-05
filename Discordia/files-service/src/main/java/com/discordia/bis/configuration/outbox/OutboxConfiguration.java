package com.discordia.bis.configuration.outbox;

import com.discordia.bis.adapter.out.logging.Slf4jWorkflowLog;
import com.discordia.bis.adapter.out.messaging.RabbitEventPublisher;
import com.discordia.bis.adapter.out.scheduled.validation.OutboxDispatchTrigger;
import com.discordia.bis.adapter.service.OutboxPublicationAdapterServiceImpl;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.usecase.outbox.dispatchOutbox.OutboxTaskDispatch;
import com.discordia.bis.configuration.task.SchedulingConfiguration;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression(ConfigVault.OUTBOX_FLOWS)
@Import({
  SchedulingConfiguration.class,
  Slf4jWorkflowLog.class,
  RabbitEventPublisher.class,
  OutboxPublicationAdapterServiceImpl.class,
  OutboxTaskDispatch.class,
  OutboxDispatchTrigger.class
})
public class OutboxConfiguration {
  @Bean
  @ConditionalOnExpression(ConfigVault.IMAGE_OUTBOX_FLOWS)
  TopicExchange avatarEventsExchange() {
    return new TopicExchange(ContractVault.EVENTS_EXCHANGE, true, false);
  }

  @Bean
  @ConditionalOnExpression(ConfigVault.IMAGE_OUTBOX_FLOWS)
  TopicExchange emojiEventsExchange() {
    return new TopicExchange(ContractVault.EMOJI_EVENTS_EXCHANGE, true, false);
  }

  @Bean
  @ConditionalOnExpression(ConfigVault.IMAGE_OUTBOX_FLOWS)
  TopicExchange serverIconEventsExchange() {
    return new TopicExchange(ContractVault.SERVER_ICON_EVENTS_EXCHANGE, true, false);
  }

  @Bean
  @ConditionalOnProperty(name = "bis.message-upload.confirmation.enabled", havingValue = "true")
  DirectExchange messageAttachmentConfirmationExchange() {
    return new DirectExchange(ContractVault.ATTACHMENT_CONFIRMATION_EXCHANGE, true, false);
  }
}
