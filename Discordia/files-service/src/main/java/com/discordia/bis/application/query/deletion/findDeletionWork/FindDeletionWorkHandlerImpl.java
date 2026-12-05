package com.discordia.bis.application.query.deletion.findDeletionWork;

import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.query.deletion.createWorkFromObligation.CreateWorkFromObligationHandler;
import com.discordia.bis.application.result.DeletionWorkResult;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public final class FindDeletionWorkHandlerImpl implements FindDeletionWorkHandler {
  private final DeletionObligationRepository deletionObligationRepository;
  private final TaskRepository taskRepository;
  private final PayloadService payloadService;
  private final TimeProvider timeProvider;

  private final CreateWorkFromObligationHandler createWorkFromObligationHandler;

  public DeletionWorkResult handle(FindDeletionWork command) {
    var claim = command.claim();
    var deletionWork =
        this.taskRepository
            .getByIdAndTokenIfOwned(claim.taskId(), claim.token())
            .filter(task -> Set.of(TaskKind.DELETE, TaskKind.RECONCILE).contains(task.kind()))
            .flatMap(
                task ->
                    this.deletionObligationRepository.getById(
                        this.payloadService.getUuidFromPayload(task.payload(), "deletion_id")))
            .filter(
                deletionObligation ->
                    !deletionObligation.notBefore().isAfter(this.timeProvider.now())
                        && Set.of(DeletionRequestState.ACTIVE, DeletionRequestState.COMPLETED)
                            .contains(deletionObligation.state()))
            .map(this.createWorkFromObligationHandler::handle);
    return new DeletionWorkResult(deletionWork);
  }
}
