package com.discordia.bis.application.service;

import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.port.in.OutboxPublicationApplicationService;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.result.PollingRegistrationResult;
import com.discordia.bis.application.result.PublicationResult;
import com.discordia.bis.application.result.TaskClaimsResult;
import com.discordia.bis.application.usecase.outbox.claimPublicationTasks.ClaimPublicationTasksUseCase;
import com.discordia.bis.application.usecase.outbox.dispatchOutbox.OutboxTaskDispatch;
import com.discordia.bis.application.usecase.outbox.publishPendingEvent.PublishPendingEventUseCase;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;

/** Fachada del flujo completo; únicamente delega en sus casos de uso. */
@Service
@ConditionalOnExpression(ConfigVault.OUTBOX_FLOWS)
@RequiredArgsConstructor
public final class OutboxPublicationApplicationServiceImpl
    implements OutboxPublicationApplicationService {
  private final ClaimPublicationTasksUseCase claimPublicationTasksUseCase;
  private final PublishPendingEventUseCase publishPendingEventUseCase;
  private final Optional<OutboxTaskDispatch> dispatch;

  @Override
  public void wake(UUID taskId) {
    dispatch.orElseThrow().getWake().handle(taskId);
  }

  @Override
  public PollingRegistrationResult startRecovery() {
    return new PollingRegistrationResult(dispatch.orElseThrow().getRecovery().handle());
  }

  @Override
  public TaskClaimsResult claimAvailable(
      int availableCapacity, String workerOwner, Duration leaseDuration) {
    return claimPublicationTasksUseCase.handle(availableCapacity, workerOwner, leaseDuration);
  }

  @Override
  public PublicationResult publish(TaskClaim publicationTaskClaim) {
    return publishPendingEventUseCase.handle(publicationTaskClaim);
  }
}
