package com.discordia.bis.application.usecase.thumbnail.dispatchThumbnail;

import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.port.out.BrokerTaskDispatchRepository;
import com.discordia.bis.application.port.out.BrokerTaskSignalPublisher;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.PeriodicScheduler;
import com.discordia.bis.application.port.out.TaskExecutor;
import com.discordia.bis.application.usecase.task.dispatchBrokerTask.BrokerTaskDispatch;
import com.discordia.bis.application.usecase.thumbnail.executeThumbnail.ExecuteThumbnailUseCase;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnExpression("${bis.thumbnail.enabled:false} && ${bis.thumbnail.event-dispatch:false}")
public final class ThumbnailTaskDispatch extends BrokerTaskDispatch {
  public ThumbnailTaskDispatch(
      BrokerTaskDispatchRepository tasks,
      BrokerTaskSignalPublisher publisher,
      ExecuteThumbnailUseCase execution,
      PeriodicScheduler scheduler,
      @Qualifier("outboxTaskExecutor") TaskExecutor executor,
      ConfigVault config) {
    super(
        tasks,
        publisher,
        execution::handle,
        BrokerTaskFlow.GENERATE_THUMBNAIL,
        scheduler,
        executor,
        config.thumbnailLease());
  }
}
