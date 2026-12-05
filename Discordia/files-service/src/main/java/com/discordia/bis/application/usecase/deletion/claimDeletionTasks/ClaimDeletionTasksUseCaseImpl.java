package com.discordia.bis.application.usecase.deletion.claimDeletionTasks;

import com.discordia.bis.application.command.deletion.claimDeletionTasks.ClaimDeletionTasks;
import com.discordia.bis.application.command.deletion.claimDeletionTasks.ClaimDeletionTasksHandler;
import com.discordia.bis.application.result.TaskClaimsResult;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
@RequiredArgsConstructor
public final class ClaimDeletionTasksUseCaseImpl implements ClaimDeletionTasksUseCase {
  private final ClaimDeletionTasksHandler handler;

  public TaskClaimsResult handle(ClaimDeletionTasks input) {
    return handler.handle(input);
  }
}
