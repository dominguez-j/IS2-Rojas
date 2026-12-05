package com.discordia.bis.application.usecase.deletion.finalizeDeletion;

import com.discordia.bis.application.command.deletion.completeDeletion.CompleteDeletion;
import com.discordia.bis.application.port.out.WorkflowLog;
import com.discordia.bis.application.result.MutationResult;
import com.discordia.bis.application.usecase.deletion.completeDeletion.CompleteDeletionUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public final class FinalizeDeletionUseCaseImpl implements FinalizeDeletionUseCase {
  private final CompleteDeletionUseCase complete;
  private final WorkflowLog log;

  public MutationResult handle(CompleteDeletion command) {
    var result = complete.handle(command);
    if (result.applied()) log.deletionCompleted(command.claim());
    return result;
  }
}
