package com.discordia.bis.application.usecase.task.pollTasks;

import com.discordia.bis.application.exception.InvalidTaskParameters;
import com.discordia.bis.application.exception.TaskExecutionFailure;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.model.valueObject.TaskPollingFlow;
import com.discordia.bis.application.policy.FailureExplanation;
import com.discordia.bis.application.port.out.TaskExecutor;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public final class PollTasksUseCaseImpl implements PollTasksUseCase {
  @Override
  public void handle(
      TaskPollingFlow flow,
      TaskExecutor executor,
      ClaimBatch claims,
      Consumer<TaskClaim> execute,
      String owner,
      Duration lease) {
    String stage = "RESERVE_CAPACITY";
    Optional<UUID> dispatchTask = Optional.empty();
    try (var capacity = executor.reserve()) {
      if (capacity.size() == 0) return;
      stage = "CLAIM_TASKS";
      var batch = claims.claim(capacity.size(), owner, lease).claims();
      if (batch.size() > capacity.size()) throw new InvalidTaskParameters();
      stage = "DISPATCH_TASK";
      for (var claim : batch) {
        dispatchTask = Optional.of(claim.taskId());
        capacity.execute(
            () -> {
              try {
                execute.accept(claim);
              } catch (RuntimeException failure) {
                throw new TaskExecutionFailure(claim, failure);
              }
            });
      }
    } catch (RuntimeException failure) {
      var entry =
          log.atWarn()
              .addKeyValue("event.action", "task.poll")
              .addKeyValue("labels.workflow", flow.name())
              .addKeyValue("event.outcome", "retry")
              .addKeyValue("error.code", "DURABLE_TASK_FAILED")
              .addKeyValue("error.type", failure.getClass().getSimpleName())
              .addKeyValue("operation_stage", stage);
      var diagnostics = new LinkedHashMap<>(FailureExplanation.describe(failure));
      dispatchTask.ifPresent(id -> diagnostics.putIfAbsent("task_id", id));
      diagnostics.forEach(entry::addKeyValue);
      entry.log(
          "Polling or dispatch failed; uncompleted claimed tasks remain recoverable after lease expiry");
    }
  }
}
