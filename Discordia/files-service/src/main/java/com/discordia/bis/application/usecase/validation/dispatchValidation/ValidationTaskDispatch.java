package com.discordia.bis.application.usecase.validation.dispatchValidation;

import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.port.out.BrokerTaskDispatchRepository;
import com.discordia.bis.application.port.out.BrokerTaskSignalPublisher;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.PeriodicScheduler;
import com.discordia.bis.application.port.out.TaskExecutor;
import com.discordia.bis.application.usecase.task.dispatchBrokerTask.BrokerTaskDispatch;
import com.discordia.bis.application.usecase.validation.executeValidation.ExecuteValidationUseCase;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnExpression(
    "${bis.validation.enabled:false} && ${bis.validation.event-dispatch:false}")
public final class ValidationTaskDispatch extends BrokerTaskDispatch {
  public ValidationTaskDispatch(
      BrokerTaskDispatchRepository tasks,
      BrokerTaskSignalPublisher publisher,
      ExecuteValidationUseCase execution,
      PeriodicScheduler scheduler,
      @Qualifier("outboxTaskExecutor") TaskExecutor executor,
      ConfigVault config) {
    super(
        tasks,
        publisher,
        execution::handle,
        BrokerTaskFlow.VALIDATE_IMAGE,
        scheduler,
        executor,
        config.validationLease());
  }
}
