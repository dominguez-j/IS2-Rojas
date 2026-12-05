package com.discordia.bis.application.model.factory.taskClaim;

import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.model.valueObject.TaskKind;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public final class TaskClaimFactoryImpl implements TaskClaimFactory {
  @Override
  public TaskClaim create(UUID id, TaskKind kind, String payload, UUID token, Instant leaseUntil) {
    return new TaskClaim(id, kind, payload, token, leaseUntil);
  }
}
