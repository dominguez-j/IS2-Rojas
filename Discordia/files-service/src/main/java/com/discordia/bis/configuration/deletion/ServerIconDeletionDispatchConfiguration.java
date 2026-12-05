package com.discordia.bis.configuration.deletion;

import com.discordia.bis.adapter.in.messaging.ServerIconDeletionWorkReceiver;
import com.discordia.bis.adapter.out.scheduled.deletion.ServerIconDeletionDispatchTrigger;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.configuration.task.BrokerTaskTopology;
import org.springframework.amqp.core.Declarables;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression(
    "${bis.deletion.enabled:false} && ${bis.deletion.server-icon-event-dispatch:false}")
@Import({ServerIconDeletionWorkReceiver.class, ServerIconDeletionDispatchTrigger.class})
public class ServerIconDeletionDispatchConfiguration {
  @Bean
  Declarables serverIconDeletionWorkTopology() {
    return BrokerTaskTopology.declare(
        ContractVault.SERVER_ICON_DELETE_WORK_EXCHANGE,
        ContractVault.SERVER_ICON_DELETE_WORK_QUEUE,
        ContractVault.SERVER_ICON_DELETE_WORK_ROUTE,
        ContractVault.SERVER_ICON_DELETE_WORK_DLX,
        ContractVault.SERVER_ICON_DELETE_WORK_DLQ,
        ContractVault.SERVER_ICON_DELETE_WORK_ALERT_QUEUE);
  }
}
