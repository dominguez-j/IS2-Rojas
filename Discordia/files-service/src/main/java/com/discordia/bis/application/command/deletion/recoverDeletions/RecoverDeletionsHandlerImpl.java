package com.discordia.bis.application.command.deletion.recoverDeletions;

import com.discordia.bis.application.model.valueObject.TaskKind;
import com.discordia.bis.application.port.out.DeletionObligationRepository;
import com.discordia.bis.application.port.out.PayloadService;
import com.discordia.bis.application.port.out.TaskRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Crea tareas de reconciliación para obligaciones activas sin trabajo pendiente. */
@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public final class RecoverDeletionsHandlerImpl implements RecoverDeletionsHandler {
  private final DeletionObligationRepository deletionObligationRepository;
  private final TaskRepository taskRepository;
  private final PayloadService payloadService;

  @Override
  public int handle(RecoverDeletions command) {
    return (int)
        this.deletionObligationRepository
            .lockRecoverable(command.uploadId(), command.cutoff(), command.limit())
            .stream()
            .filter(
                obligation ->
                    this.taskRepository.enqueueTask(
                        obligation.reconciliationTaskKey(),
                        TaskKind.RECONCILE,
                        this.payloadService.buildPayloadFromUuid(
                            "deletion_id", obligation.deletionId()),
                        obligation.notBefore()))
            .count();
  }
}
