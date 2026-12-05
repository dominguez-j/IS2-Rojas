package com.discordia.bis.application.command.outbox.claimPublicationTasks;

import com.discordia.bis.application.model.valueObject.TaskKind;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.result.TaskClaimsResult;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnExpression(ConfigVault.OUTBOX_FLOWS)
public final class ClaimPublicationTasksHandlerImpl implements ClaimPublicationTasksHandler {
  private final TaskRepository tasks;

  @Override
  public TaskClaimsResult handle(ClaimPublicationTasks command) {
    return new TaskClaimsResult(
        tasks.claimTasksWithKind(
            Set.of(TaskKind.PUBLISH_OUTBOX), command.capacity(), command.owner(), command.lease()));
  }
}
