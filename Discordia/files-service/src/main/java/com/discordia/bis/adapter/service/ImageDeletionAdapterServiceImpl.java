package com.discordia.bis.adapter.service;

import com.discordia.bis.application.command.deletion.claimDeletionTasks.ClaimDeletionTasks;
import com.discordia.bis.application.model.valueObject.DeletionRequest;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.port.in.ImageDeletionApplicationService;
import com.discordia.bis.application.result.DeletionAdmissionResult;
import com.discordia.bis.application.result.DeletionResult;
import com.discordia.bis.application.result.PollingRegistrationResult;
import com.discordia.bis.application.result.TaskClaimsResult;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public final class ImageDeletionAdapterServiceImpl implements ImageDeletionAdapterService {
  private final ImageDeletionApplicationService application;

  @Override
  public void wakeReconciliation(UUID taskId) {
    application.wakeReconciliation(taskId);
  }

  @Override
  public void executeReconciliation(UUID taskId) {
    application.executeReconciliation(taskId);
  }

  @Override
  public PollingRegistrationResult startReconciliationRecovery() {
    return application.startReconciliationRecovery();
  }

  @Override
  public void wakeEmojiDeletion(UUID taskId) {
    application.wakeEmojiDeletion(taskId);
  }

  @Override
  public void executeEmojiDeletion(UUID taskId) {
    application.executeEmojiDeletion(taskId);
  }

  @Override
  public PollingRegistrationResult startEmojiDeletionRecovery() {
    return application.startEmojiDeletionRecovery();
  }

  @Override
  public void wakeServerIconDeletion(UUID taskId) {
    application.wakeServerIconDeletion(taskId);
  }

  @Override
  public void executeServerIconDeletion(UUID taskId) {
    application.executeServerIconDeletion(taskId);
  }

  @Override
  public PollingRegistrationResult startServerIconDeletionRecovery() {
    return application.startServerIconDeletionRecovery();
  }

  @Override
  public void wakeAvatarDeletion(UUID taskId) {
    application.wakeAvatarDeletion(taskId);
  }

  @Override
  public void executeAvatarDeletion(UUID taskId) {
    application.executeAvatarDeletion(taskId);
  }

  @Override
  public PollingRegistrationResult startAvatarDeletionRecovery() {
    return application.startAvatarDeletionRecovery();
  }

  public DeletionAdmissionResult admit(DeletionRequest request) {
    return application.admit(request);
  }

  public TaskClaimsResult claimAvailable(int capacity, String owner, Duration lease) {
    return application.claimAvailable(new ClaimDeletionTasks(capacity, owner, lease));
  }

  public DeletionResult delete(TaskClaim claim) {
    return application.delete(claim);
  }

  public int recover(int limit) {
    return application.recover(limit);
  }
}
