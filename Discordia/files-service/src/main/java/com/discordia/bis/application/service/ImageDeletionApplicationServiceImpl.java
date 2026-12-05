package com.discordia.bis.application.service;

import com.discordia.bis.application.command.deletion.claimDeletionTasks.ClaimDeletionTasks;
import com.discordia.bis.application.model.valueObject.DeletionRequest;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.port.in.ImageDeletionApplicationService;
import com.discordia.bis.application.result.DeletionAdmissionResult;
import com.discordia.bis.application.result.DeletionResult;
import com.discordia.bis.application.result.PollingRegistrationResult;
import com.discordia.bis.application.result.TaskClaimsResult;
import com.discordia.bis.application.usecase.deletion.admitDeletion.AdmitDeletionUseCase;
import com.discordia.bis.application.usecase.deletion.claimDeletionTasks.ClaimDeletionTasksUseCase;
import com.discordia.bis.application.usecase.deletion.dispatchAvatarDeletion.AvatarDeletionTaskDispatch;
import com.discordia.bis.application.usecase.deletion.dispatchEmojiDeletion.EmojiDeletionTaskDispatch;
import com.discordia.bis.application.usecase.deletion.dispatchReconciliation.ReconciliationTaskDispatch;
import com.discordia.bis.application.usecase.deletion.dispatchServerIconDeletion.ServerIconDeletionTaskDispatch;
import com.discordia.bis.application.usecase.deletion.executeDeletion.ExecuteDeletionUseCase;
import com.discordia.bis.application.usecase.deletion.recoverDeletions.RecoverDeletionsUseCase;
import com.discordia.bis.application.usecase.deletion.recoverReconciliation.ScheduleReconciliationRecoveryUseCase;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Fachada del flujo completo; únicamente delega en sus casos de uso. */
@Service
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
@RequiredArgsConstructor
public final class ImageDeletionApplicationServiceImpl implements ImageDeletionApplicationService {
  private final AdmitDeletionUseCase admitDeletionUseCase;
  private final ClaimDeletionTasksUseCase claimDeletionTasksHandler;
  private final ExecuteDeletionUseCase executeDeletionUseCase;
  private final RecoverDeletionsUseCase recoverDeletionsHandler;
  private final Optional<AvatarDeletionTaskDispatch> avatarDispatch;
  private final Optional<EmojiDeletionTaskDispatch> emojiDispatch;
  private final Optional<ServerIconDeletionTaskDispatch> serverIconDispatch;
  private final Optional<ReconciliationTaskDispatch> reconciliationDispatch;
  private final Optional<ScheduleReconciliationRecoveryUseCase> reconciliationRecovery;

  @Override
  public void wakeReconciliation(UUID taskId) {
    reconciliationDispatch.orElseThrow().getWake().handle(taskId);
  }

  @Override
  public void executeReconciliation(UUID taskId) {
    reconciliationDispatch.orElseThrow().getExecution().handle(taskId);
  }

  @Override
  public PollingRegistrationResult startReconciliationRecovery() {
    return reconciliationRecovery.orElseThrow().handle();
  }

  @Override
  public void wakeEmojiDeletion(UUID taskId) {
    emojiDispatch.orElseThrow().getWake().handle(taskId);
  }

  @Override
  public void executeEmojiDeletion(UUID taskId) {
    emojiDispatch.orElseThrow().getExecution().handle(taskId);
  }

  @Override
  public PollingRegistrationResult startEmojiDeletionRecovery() {
    return new PollingRegistrationResult(emojiDispatch.orElseThrow().getRecovery().handle());
  }

  @Override
  public void wakeServerIconDeletion(UUID taskId) {
    serverIconDispatch.orElseThrow().getWake().handle(taskId);
  }

  @Override
  public void executeServerIconDeletion(UUID taskId) {
    serverIconDispatch.orElseThrow().getExecution().handle(taskId);
  }

  @Override
  public PollingRegistrationResult startServerIconDeletionRecovery() {
    return new PollingRegistrationResult(serverIconDispatch.orElseThrow().getRecovery().handle());
  }

  @Override
  public void wakeAvatarDeletion(UUID taskId) {
    avatarDispatch.orElseThrow().getWake().handle(taskId);
  }

  @Override
  public void executeAvatarDeletion(UUID taskId) {
    avatarDispatch.orElseThrow().getExecution().handle(taskId);
  }

  @Override
  public PollingRegistrationResult startAvatarDeletionRecovery() {
    return new PollingRegistrationResult(avatarDispatch.orElseThrow().getRecovery().handle());
  }

  @Override
  public DeletionAdmissionResult admit(DeletionRequest deletionRequest) {
    return this.admitDeletionUseCase.handle(deletionRequest);
  }

  @Override
  public TaskClaimsResult claimAvailable(ClaimDeletionTasks claimDeletionTasks) {
    return this.claimDeletionTasksHandler.handle(claimDeletionTasks);
  }

  @Override
  public DeletionResult delete(TaskClaim deletionTaskClaim) {
    return this.executeDeletionUseCase.handle(deletionTaskClaim);
  }

  @Override
  public int recover(int recoveryLimit) {
    return this.recoverDeletionsHandler.handle(recoveryLimit);
  }
}
