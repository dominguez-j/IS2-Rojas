package com.discordia.bis.adapter.out.persistence.mapper;

import com.discordia.bis.adapter.out.scheduled.BrokerTaskAdmitted;
import com.discordia.bis.adapter.out.scheduled.TaskAdmissionEvent;
import com.discordia.bis.adapter.out.scheduled.validation.OutboxTaskAdmitted;
import com.discordia.bis.application.model.valueObject.BrokerTaskFlow;
import com.discordia.bis.application.model.valueObject.TaskKind;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

@Component
public final class TaskAdmissionEventFactoryImpl implements TaskAdmissionEventFactory {
  @Override
  public Optional<TaskAdmissionEvent> create(
      TaskKind kind, UUID taskId, Supplier<Optional<BrokerTaskFlow>> deletionFlow) {
    return switch (kind) {
      case PUBLISH_OUTBOX -> Optional.of(new OutboxTaskAdmitted(taskId));
      case VALIDATE_IMAGE ->
          Optional.of(new BrokerTaskAdmitted(BrokerTaskFlow.VALIDATE_IMAGE, taskId));
      case GENERATE_THUMBNAIL ->
          Optional.of(new BrokerTaskAdmitted(BrokerTaskFlow.GENERATE_THUMBNAIL, taskId));
      case RECONCILE -> Optional.of(new BrokerTaskAdmitted(BrokerTaskFlow.RECONCILE, taskId));
      case DELETE -> deletionFlow.get().map(flow -> new BrokerTaskAdmitted(flow, taskId));
      case RECOVER_MISSING_THUMBNAILS -> Optional.empty();
    };
  }
}
