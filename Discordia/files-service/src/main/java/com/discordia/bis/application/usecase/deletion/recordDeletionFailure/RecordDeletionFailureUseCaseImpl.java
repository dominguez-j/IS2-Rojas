package com.discordia.bis.application.usecase.deletion.recordDeletionFailure;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.TaskClaim;
import com.discordia.bis.application.model.valueObject.WorkerTaskState;
import com.discordia.bis.application.port.out.DeletionObligationRepository;
import com.discordia.bis.application.port.out.TaskRepository;
import com.discordia.bis.application.port.out.TransactionManager;
import com.discordia.bis.application.port.out.UploadControlRepository;
import com.discordia.bis.application.query.deletion.findDeletionWork.FindDeletionWork;
import com.discordia.bis.application.query.deletion.findDeletionWork.FindDeletionWorkHandler;
import com.discordia.bis.application.result.DeletionFailureResult;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public class RecordDeletionFailureUseCaseImpl implements RecordDeletionFailureUseCase {
  private final UploadControlRepository uploadControlRepository;
  private final DeletionObligationRepository deletionObligationRepository;
  private final TaskRepository taskRepository;
  private final TransactionManager transactionManager;

  private final FindDeletionWorkHandler findDeletionWorkHandler;

  @Override
  public DeletionFailureResult handle(TaskClaim taskClaim) {
    return this.transactionManager.transact(
        () -> {
          var work = this.findDeletionWorkHandler.handle(new FindDeletionWork(taskClaim)).work();
          if (work.isEmpty()) return new DeletionFailureResult(false, false);
          this.uploadControlRepository
              .lockById(work.orElseThrow().uploadId())
              .orElseThrow(MessageConflict::new);
          if (!taskRepository.recordFailure(taskClaim.taskId(), taskClaim.token()))
            return new DeletionFailureResult(false, false);
          var task = taskRepository.getById(taskClaim.taskId()).orElseThrow(MessageConflict::new);
          boolean exhausted = WorkerTaskState.EXHAUSTED.equals(task.state());
          if (exhausted) {
            this.deletionObligationRepository.exhaustObligationByIdOrFail(
                work.orElseThrow().deletionId());
          }
          return new DeletionFailureResult(true, exhausted);
        });
  }
}
