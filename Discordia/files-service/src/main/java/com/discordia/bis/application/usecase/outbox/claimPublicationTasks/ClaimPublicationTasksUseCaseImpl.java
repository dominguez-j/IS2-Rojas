package com.discordia.bis.application.usecase.outbox.claimPublicationTasks;

import com.discordia.bis.application.command.outbox.claimPublicationTasks.ClaimPublicationTasks;
import com.discordia.bis.application.command.outbox.claimPublicationTasks.ClaimPublicationTasksHandler;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.result.TaskClaimsResult;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

/** Reserva tareas PUBLISH_OUTBOX para la capacidad disponible del publicador. */
@RequiredArgsConstructor
@Component
@ConditionalOnExpression(ConfigVault.OUTBOX_FLOWS)
public final class ClaimPublicationTasksUseCaseImpl implements ClaimPublicationTasksUseCase {
  private final ClaimPublicationTasksHandler claimPublicationTasksHandler;

  @Override
  public TaskClaimsResult handle(
      int availableCapacity, String workerOwner, Duration leaseDuration) {
    return claimPublicationTasksHandler.handle(
        new ClaimPublicationTasks(availableCapacity, workerOwner, leaseDuration));
  }
}
