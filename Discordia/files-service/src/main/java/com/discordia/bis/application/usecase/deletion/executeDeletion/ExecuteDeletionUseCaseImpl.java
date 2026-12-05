package com.discordia.bis.application.usecase.deletion.executeDeletion;

import com.discordia.bis.application.command.deletion.completeDeletion.CompleteDeletion;
import com.discordia.bis.application.command.deletion.renewDeletionLease.RenewDeletionLease;
import com.discordia.bis.application.command.deletion.renewDeletionLease.RenewDeletionLeaseHandler;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.DeletionStorage;
import com.discordia.bis.application.port.out.WorkflowLog;
import com.discordia.bis.application.query.deletion.findDeletionWork.FindDeletionWork;
import com.discordia.bis.application.result.DeletionResult;
import com.discordia.bis.application.usecase.deletion.finalizeDeletion.FinalizeDeletionUseCase;
import com.discordia.bis.application.usecase.deletion.recordDeletionFailure.RecordDeletionFailureUseCase;
import com.discordia.bis.application.usecase.deletion.transactionallyFindDeletionWork.TransactionallyFindDeletionWorkUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Ejecuta una baja reclamada: instala marcadores, renueva la reserva, limpia versiones y confirma.
 * Las llamadas externas quedan fuera de transacciones de base.
 */
@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public final class ExecuteDeletionUseCaseImpl implements ExecuteDeletionUseCase {
  private final TransactionallyFindDeletionWorkUseCase transactionallyFindDeletionWorkUseCase;
  private final FinalizeDeletionUseCase finalizeDeletionUseCase;
  private final RecordDeletionFailureUseCase recordDeletionFailureUseCase;
  private final DeletionStorage deletionStorage;
  private final RenewDeletionLeaseHandler renewDeletionLeaseHandler;
  private final WorkflowLog workflowLog;
  private final ConfigVault configVault;

  @Override
  public DeletionResult handle(TaskClaim deletionTaskClaim) {
    try {
      var authorizedDeletionWork =
          transactionallyFindDeletionWorkUseCase
              .handle(new FindDeletionWork(deletionTaskClaim))
              .work();
      if (authorizedDeletionWork.isEmpty()) return DeletionResult.STALE;
      deletionStorage.fence(authorizedDeletionWork.orElseThrow());
      if (!renewDeletionLeaseHandler
          .handle(new RenewDeletionLease(deletionTaskClaim, configVault.deletionLease()))
          .applied()) return DeletionResult.STALE;
      deletionStorage.deleteAuthorizedVersions(authorizedDeletionWork.orElseThrow());
      return finalizeDeletionUseCase.handle(new CompleteDeletion(deletionTaskClaim)).applied()
          ? DeletionResult.COMPLETED
          : DeletionResult.STALE;
    } catch (RuntimeException technicalFailure) {
      var recordedFailure = recordDeletionFailureUseCase.handle(deletionTaskClaim);
      if (recordedFailure.recorded())
        workflowLog.deletionFailed(
            deletionTaskClaim, technicalFailure, recordedFailure.exhausted());
      return DeletionResult.RETRY;
    }
  }
}
