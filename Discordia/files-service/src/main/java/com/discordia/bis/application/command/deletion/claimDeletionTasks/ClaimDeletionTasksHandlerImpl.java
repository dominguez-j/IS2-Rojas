package com.discordia.bis.application.command.deletion.claimDeletionTasks;

import com.discordia.bis.application.model.valueObject.TaskKind;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.result.TaskClaimsResult;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public final class ClaimDeletionTasksHandlerImpl implements ClaimDeletionTasksHandler {
  private final TaskRepository tasks;

  public TaskClaimsResult handle(ClaimDeletionTasks command) {
    return new TaskClaimsResult(
        tasks.claimTasksWithKind(
            Set.of(TaskKind.DELETE, TaskKind.RECONCILE),
            command.capacity(),
            command.owner(),
            command.lease()));
  }
}
