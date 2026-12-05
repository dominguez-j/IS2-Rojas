package com.discordia.bis.configuration.deletion;

import com.discordia.bis.adapter.in.messaging.AvatarDeletionWorkReceiver;
import com.discordia.bis.adapter.out.scheduled.deletion.AvatarDeletionDispatchTrigger;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.configuration.task.BrokerTaskTopology;
import org.springframework.amqp.core.Declarables;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression(
    "${bis.deletion.enabled:false} && ${bis.deletion.avatar-event-dispatch:false}")
@Import({AvatarDeletionWorkReceiver.class, AvatarDeletionDispatchTrigger.class})
public class AvatarDeletionDispatchConfiguration {
  @Bean
  Declarables avatarDeletionWorkTopology() {
    return BrokerTaskTopology.declare(
        ContractVault.AVATAR_DELETE_WORK_EXCHANGE,
        ContractVault.AVATAR_DELETE_WORK_QUEUE,
        ContractVault.AVATAR_DELETE_WORK_ROUTE,
        ContractVault.AVATAR_DELETE_WORK_DLX,
        ContractVault.AVATAR_DELETE_WORK_DLQ,
        ContractVault.AVATAR_DELETE_WORK_ALERT_QUEUE);
  }
}
