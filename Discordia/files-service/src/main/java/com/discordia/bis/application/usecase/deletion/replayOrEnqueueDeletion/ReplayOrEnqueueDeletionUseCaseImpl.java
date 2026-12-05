package com.discordia.bis.application.usecase.deletion.replayOrEnqueueDeletion;

import com.discordia.bis.application.command.deletion.enqueDeletionTask.EnqueueDeletionTaskHandler;
import com.discordia.bis.application.command.deletion.replayDeletion.ReplayDeletionHandler;
import com.discordia.bis.application.model.valueObject.DeletionRequestState;
import com.discordia.bis.application.result.ReplayOrEnqueueDeletionResult;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public class ReplayOrEnqueueDeletionUseCaseImpl implements ReplayOrEnqueueDeletionUseCase {
  private final ReplayDeletionHandler replayDeletionHandler;
  private final EnqueueDeletionTaskHandler enqueueDeletionTaskHandler;

  @Override
  public ReplayOrEnqueueDeletionResult handle(ReplayOrEnqueueDeletion replayOrEnqueueDeletion) {
    var request = replayOrEnqueueDeletion.request();
    var obligation = replayOrEnqueueDeletion.obligation();
    var previous = replayOrEnqueueDeletion.previous();
    if (DeletionRequestState.COMPLETED.equals(obligation.state())) {
      this.replayDeletionHandler.handle(request);
    } else if (previous == 0 || DeletionRequestState.EXHAUSTED.equals(obligation.state())) {
      this.enqueueDeletionTaskHandler.handle(request);
      return new ReplayOrEnqueueDeletionResult(true);
    }
    return new ReplayOrEnqueueDeletionResult(false);
  }
}
