package com.discordia.bis.configuration.deletion;

import com.discordia.bis.adapter.in.messaging.ReconciliationWorkReceiver;
import com.discordia.bis.adapter.out.scheduled.deletion.ReconciliationDispatchTrigger;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.configuration.task.BrokerTaskTopology;
import org.springframework.amqp.core.Declarables;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression(
    "${bis.deletion.enabled:false} && ${bis.deletion.reconciliation-event-dispatch:false}")
@Import({ReconciliationWorkReceiver.class, ReconciliationDispatchTrigger.class})
public class ReconciliationDispatchConfiguration {
  @Bean
  Declarables emojiDeletionWorkTopology() {
    return BrokerTaskTopology.declare(
        ContractVault.RECONCILE_WORK_EXCHANGE,
        ContractVault.RECONCILE_WORK_QUEUE,
        ContractVault.RECONCILE_WORK_ROUTE,
        ContractVault.RECONCILE_WORK_DLX,
        ContractVault.RECONCILE_WORK_DLQ,
        ContractVault.RECONCILE_WORK_ALERT_QUEUE);
  }
}
