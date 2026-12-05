package com.discordia.bis.application.exception;

import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.model.valueObject.TaskKind;
import java.util.UUID;
import lombok.Getter;

/** Conserva la identidad de una tarea cuyo fallo escapó del flujo; nunca conserva su payload. */
@Getter
public final class TaskExecutionFailure extends RuntimeException {
  private final UUID taskId;
  private final TaskKind taskKind;

  public TaskExecutionFailure(TaskClaim claim, RuntimeException cause) {
    super("Claimed task execution failed before a durable outcome could be confirmed", cause);
    this.taskId = claim.taskId();
    this.taskKind = claim.kind();
  }
}
