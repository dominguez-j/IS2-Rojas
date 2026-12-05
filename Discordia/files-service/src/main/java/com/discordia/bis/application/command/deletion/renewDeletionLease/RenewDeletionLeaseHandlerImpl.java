package com.discordia.bis.application.command.deletion.renewDeletionLease;

import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.result.MutationResult;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public final class RenewDeletionLeaseHandlerImpl implements RenewDeletionLeaseHandler {
  private final TaskRepository tasks;

  public MutationResult handle(RenewDeletionLease command) {
    return new MutationResult(
        tasks.extendTokenDurationForTask(
            command.claim().taskId(), command.claim().token(), command.lease()));
  }
}
