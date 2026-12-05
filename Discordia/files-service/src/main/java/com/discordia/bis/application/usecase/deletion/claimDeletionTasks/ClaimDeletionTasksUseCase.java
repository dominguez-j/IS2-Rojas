package com.discordia.bis.application.usecase.deletion.claimDeletionTasks;

import com.discordia.bis.application.command.deletion.claimDeletionTasks.ClaimDeletionTasks;
import com.discordia.bis.application.result.TaskClaimsResult;

/** Expone la operación durable de claimDeletionTasks sin ejecutar GCS. */
public interface ClaimDeletionTasksUseCase {
  /**
   * @param input entrada válida de la operación
   * @return resultado de la operación confirmada
   */
  TaskClaimsResult handle(ClaimDeletionTasks input);
}
