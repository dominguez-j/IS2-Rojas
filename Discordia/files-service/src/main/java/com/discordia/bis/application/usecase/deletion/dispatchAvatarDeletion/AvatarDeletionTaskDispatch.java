package com.discordia.bis.application.usecase.deletion.dispatchAvatarDeletion;

import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.port.out.BrokerTaskDispatchRepository;
import com.discordia.bis.application.port.out.BrokerTaskSignalPublisher;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.PeriodicScheduler;
import com.discordia.bis.application.port.out.TaskExecutor;
import com.discordia.bis.application.usecase.deletion.executeDeletion.ExecuteDeletionUseCase;
import com.discordia.bis.application.usecase.task.dispatchBrokerTask.BrokerTaskDispatch;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnExpression(
    "${bis.deletion.enabled:false} && ${bis.deletion.avatar-event-dispatch:false}")
public final class AvatarDeletionTaskDispatch extends BrokerTaskDispatch {
  public AvatarDeletionTaskDispatch(
      BrokerTaskDispatchRepository tasks,
      BrokerTaskSignalPublisher publisher,
      ExecuteDeletionUseCase execution,
      PeriodicScheduler scheduler,
      @Qualifier("deletionTaskExecutor") TaskExecutor executor,
      ConfigVault config) {
    super(
        tasks,
        publisher,
        execution::handle,
        BrokerTaskFlow.AVATAR_DELETE,
        scheduler,
        executor,
        config.deletionLease());
  }
}
