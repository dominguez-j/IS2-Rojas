package com.discordia.bis.application.usecase.deletion.completeDeletion;

import com.discordia.bis.application.command.deletion.completeDeletion.CompleteDeletion;
import com.discordia.bis.application.command.promotion.cleanPromotions.CleanPromotionsHandler;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.DeletionRequestState;
import com.discordia.bis.application.port.out.*;
import com.discordia.bis.application.query.deletion.findDeletionWork.FindDeletionWork;
import com.discordia.bis.application.query.deletion.findDeletionWork.FindDeletionWorkHandler;
import com.discordia.bis.application.result.MutationResult;
import com.discordia.bis.application.usecase.deletion.completeDeletionReceipts.CompleteDeletionReceiptsUseCase;
import com.discordia.bis.application.usecase.deletion.publishDeletionResult.PublishDeletionResultUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public final class CompleteDeletionUseCaseImpl implements CompleteDeletionUseCase {
  private final UploadControlRepository uploadControlRepository;
  private final DeletionObligationRepository deletionObligationRepository;
  private final TaskRepository taskRepository;
  private final TransactionManager transactionManager;

  private final FindDeletionWorkHandler findDeletionWorkHandler;
  private final CleanPromotionsHandler cleanPromotionsHandler;
  private final PublishDeletionResultUseCase publishDeletionResultUseCase;
  private final CompleteDeletionReceiptsUseCase completeDeletionReceiptsUseCase;

  public MutationResult handle(CompleteDeletion command) {
    var claim = command.claim();
    return new MutationResult(
        this.transactionManager.transact(
            () -> {
              var work = this.findDeletionWorkHandler.handle(new FindDeletionWork(claim)).work();
              if (work.isEmpty()) return false;
              var current = work.orElseThrow();
              this.uploadControlRepository
                  .lockById(current.uploadId())
                  .orElseThrow(MessageConflict::new);
              if (!taskRepository.markTaskCompleted(claim.taskId(), claim.token())) return false;
              var obligation =
                  this.deletionObligationRepository
                      .getById(current.deletionId())
                      .orElseThrow(MessageConflict::new);
              this.cleanPromotionsHandler.handle(current.uploadId());
              if (DeletionRequestState.ACTIVE.equals(obligation.state())) {
                var result =
                    this.deletionObligationRepository
                        .markCompletedAndGet(obligation.deletionId())
                        .orElseThrow(MessageConflict::new);
                this.publishDeletionResultUseCase.handle(result);
              }
              this.completeDeletionReceiptsUseCase.handle(current.deletionId());
              return true;
            }));
  }
}
