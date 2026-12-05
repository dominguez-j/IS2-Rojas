package com.discordia.bis.application.command.deletion.enqueDeletionTask;

import com.discordia.bis.application.model.valueObject.DeletionRequest;
import com.discordia.bis.application.model.valueObject.TaskKind;
import com.discordia.bis.application.port.out.PayloadService;
import com.discordia.bis.application.port.out.TaskRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public class EnqueueDeletionTaskHandlerImpl implements EnqueueDeletionTaskHandler {
  private final TaskRepository taskRepository;
  private final PayloadService payloadService;

  @Override
  public void handle(DeletionRequest deletionRequest) {
    this.taskRepository.enqueueTask(
        "delete:" + deletionRequest.deletionId() + ':' + deletionRequest.requestNo(),
        TaskKind.DELETE,
        this.payloadService.buildPayloadFromUuid("deletion_id", deletionRequest.deletionId()),
        deletionRequest.notBefore());
  }
}
