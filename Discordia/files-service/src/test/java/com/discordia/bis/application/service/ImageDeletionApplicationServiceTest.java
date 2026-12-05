package com.discordia.bis.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.discordia.bis.adapter.service.ImageDeletionAdapterServiceImpl;
import com.discordia.bis.application.command.deletion.claimDeletionTasks.*;
import com.discordia.bis.application.command.deletion.renewDeletionLease.RenewDeletionLeaseHandlerImpl;
import com.discordia.bis.application.exception.PersistenceFailure;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.result.*;
import com.discordia.bis.application.result.DeletionResult;
import com.discordia.bis.application.usecase.deletion.admitDeletion.AdmitDeletionUseCase;
import com.discordia.bis.application.usecase.deletion.claimDeletionTasks.ClaimDeletionTasksUseCaseImpl;
import com.discordia.bis.application.usecase.deletion.completeDeletion.CompleteDeletionUseCase;
import com.discordia.bis.application.usecase.deletion.executeDeletion.ExecuteDeletionUseCaseImpl;
import com.discordia.bis.application.usecase.deletion.finalizeDeletion.FinalizeDeletionUseCaseImpl;
import com.discordia.bis.application.usecase.deletion.recordDeletionFailure.RecordDeletionFailureUseCase;
import com.discordia.bis.application.usecase.deletion.recoverDeletions.RecoverDeletionsUseCase;
import com.discordia.bis.application.usecase.deletion.transactionallyFindDeletionWork.TransactionallyFindDeletionWorkUseCase;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.discordia.bis.support.TestVaults;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class ImageDeletionApplicationServiceTest {
  private final TransactionallyFindDeletionWorkUseCase find =
      mock(TransactionallyFindDeletionWorkUseCase.class);
  private final CompleteDeletionUseCase complete = mock(CompleteDeletionUseCase.class);
  private final RecordDeletionFailureUseCase failure = mock(RecordDeletionFailureUseCase.class);
  private final AdmitDeletionUseCase admit = mock(AdmitDeletionUseCase.class);
  private final RecoverDeletionsUseCase recover = mock(RecoverDeletionsUseCase.class);
  private final TaskRepository tasks = mock(TaskRepository.class);
  private final DeletionStorage storage = mock(DeletionStorage.class);
  private final WorkflowLog log = mock(WorkflowLog.class);
  private final ImageDeletionApplicationServiceImpl application =
      new ImageDeletionApplicationServiceImpl(
          admit,
          new ClaimDeletionTasksUseCaseImpl(new ClaimDeletionTasksHandlerImpl(tasks)),
          new ExecuteDeletionUseCaseImpl(
              find,
              new FinalizeDeletionUseCaseImpl(complete, log),
              failure,
              storage,
              new RenewDeletionLeaseHandlerImpl(tasks),
              log,
              TestVaults.config("pending-bucket", "validated-bucket")),
          recover,
          java.util.Optional.empty(),
          java.util.Optional.empty(),
          java.util.Optional.empty(),
          java.util.Optional.empty(),
          java.util.Optional.empty());
  private final TaskClaim claim =
      new TaskClaim(
          UUID.randomUUID(),
          TaskKind.DELETE,
          "{}",
          UUID.randomUUID(),
          Instant.now().plusSeconds(120));
  private final UUID upload = UUID.randomUUID();
  private final DeletionWork work =
      new DeletionWork(
          UUID.randomUUID(),
          upload,
          UploadKind.AVATAR,
          List.of(new ObjectLocation("pending", "pending/" + upload)));

  @Test
  void successfulProcessingFencesBeforeDeletionAndCommitsBeforeLogging() {
    when(find.handle(any())).thenReturn(new DeletionWorkResult(Optional.of(work)));
    when(tasks.extendTokenDurationForTask(any(), any(), any())).thenReturn(true);
    when(complete.handle(any())).thenReturn(new MutationResult(true));
    assertThat(application.delete(claim)).isEqualTo(DeletionResult.COMPLETED);
    var order = inOrder(find, storage, tasks, complete, log);
    order.verify(find).handle(any());
    order.verify(storage).fence(work);
    order
        .verify(tasks)
        .extendTokenDurationForTask(claim.taskId(), claim.token(), Duration.ofMinutes(2));
    order.verify(storage).deleteAuthorizedVersions(work);
    order.verify(complete).handle(any());
    order.verify(log).deletionCompleted(claim);
  }

  @Test
  void missingOrExpiredClaimsNeverStartGcsWork() {
    when(find.handle(any())).thenReturn(new DeletionWorkResult(Optional.empty()));
    assertThat(application.delete(claim)).isEqualTo(DeletionResult.STALE);
    verifyNoInteractions(storage);
  }

  @Test
  void lossOfReservationAfterFenceStopsBeforeDeletingAndConfirming() {
    when(find.handle(any())).thenReturn(new DeletionWorkResult(Optional.of(work)));
    assertThat(application.delete(claim)).isEqualTo(DeletionResult.STALE);
    verify(storage, never()).deleteAuthorizedVersions(any());
    verifyNoInteractions(complete);
  }

  @Test
  void technicalFailureRecordsFailureAndNeverProducesSuccessLog() {
    when(find.handle(any())).thenReturn(new DeletionWorkResult(Optional.of(work)));
    when(failure.handle(claim)).thenReturn(new DeletionFailureResult(true, false));
    doThrow(new IllegalStateException("safe")).when(storage).fence(work);
    assertThat(application.delete(claim)).isEqualTo(DeletionResult.RETRY);
    verify(failure).handle(claim);
    verify(log).deletionFailed(eq(claim), any(), eq(false));
    verify(log, never()).deletionCompleted(any());
  }

  @Test
  void facadeAndAdapterDelegateAdmissionClaimAndTargetedRecovery() {
    var request =
        new DeletionRequest(
            UUID.randomUUID(),
            work.deletionId(),
            1,
            upload,
            "REMOVED",
            Instant.now(),
            UploadKind.AVATAR);
    when(admit.handle(request)).thenReturn(new DeletionAdmissionResult(true));
    when(tasks.claimTasksWithKind(anySet(), anyInt(), anyString(), any()))
        .thenReturn(List.of(claim));
    when(recover.handle(100)).thenReturn(3);
    var adapter = new ImageDeletionAdapterServiceImpl(application);
    assertThat(adapter.admit(request).accepted()).isTrue();
    assertThat(adapter.claimAvailable(2, "owner", Duration.ofMinutes(2)).claims())
        .containsExactly(claim);
    assertThat(adapter.recover(100)).isEqualTo(3);
    verify(tasks)
        .claimTasksWithKind(
            Set.of(TaskKind.DELETE, TaskKind.RECONCILE), 2, "owner", Duration.ofMinutes(2));
    when(find.handle(any())).thenReturn(new DeletionWorkResult(Optional.empty()));
    assertThat(adapter.delete(claim)).isEqualTo(DeletionResult.STALE);
  }

  @Test
  void persistenceFailureDuringAuthorizationDoesNotStartGcsOrConfirmDeletion() {
    var problem = new PersistenceFailure(new IllegalStateException("database unavailable"));
    when(find.handle(any())).thenThrow(problem);
    when(failure.handle(claim)).thenReturn(new DeletionFailureResult(true, false));

    assertThat(application.delete(claim)).isEqualTo(DeletionResult.RETRY);

    verify(failure).handle(claim);
    verify(log).deletionFailed(claim, problem, false);
    verify(log, never()).deletionCompleted(any());
    verifyNoInteractions(storage, complete);
  }
}
