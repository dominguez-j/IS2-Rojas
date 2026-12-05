package com.discordia.bis.configuration.deletion;

import com.discordia.bis.adapter.in.messaging.EmojiDeletionWorkReceiver;
import com.discordia.bis.adapter.out.scheduled.deletion.EmojiDeletionDispatchTrigger;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.configuration.task.BrokerTaskTopology;
import org.springframework.amqp.core.Declarables;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression(
    "${bis.deletion.enabled:false} && ${bis.deletion.emoji-event-dispatch:false}")
@Import({EmojiDeletionWorkReceiver.class, EmojiDeletionDispatchTrigger.class})
public class EmojiDeletionDispatchConfiguration {
  @Bean
  Declarables emojiDeletionWorkTopology() {
    return BrokerTaskTopology.declare(
        ContractVault.EMOJI_DELETE_WORK_EXCHANGE,
        ContractVault.EMOJI_DELETE_WORK_QUEUE,
        ContractVault.EMOJI_DELETE_WORK_ROUTE,
        ContractVault.EMOJI_DELETE_WORK_DLX,
        ContractVault.EMOJI_DELETE_WORK_DLQ,
        ContractVault.EMOJI_DELETE_WORK_ALERT_QUEUE);
  }
}
