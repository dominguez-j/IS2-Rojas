package com.discordia.bis.adapter.service;

import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.port.in.OutboxPublicationApplicationService;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.result.PollingRegistrationResult;
import com.discordia.bis.application.result.PublicationResult;
import com.discordia.bis.application.result.TaskClaimsResult;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;

@RequiredArgsConstructor
@Service
@ConditionalOnExpression(ConfigVault.OUTBOX_FLOWS)
public final class OutboxPublicationAdapterServiceImpl implements OutboxPublicationAdapterService {
  private final OutboxPublicationApplicationService application;

  @Override
  public void wake(UUID taskId) {
    application.wake(taskId);
  }

  @Override
  public PollingRegistrationResult startRecovery() {
    return application.startRecovery();
  }

  @Override
  public TaskClaimsResult claimAvailable(int capacity, String owner, Duration lease) {
    return application.claimAvailable(capacity, owner, lease);
  }

  @Override
  public PublicationResult publish(TaskClaim claim) {
    return application.publish(claim);
  }
}
