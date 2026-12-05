package com.discordia.bis.application.usecase.deletion.transactionallyFindDeletionWork;

import com.discordia.bis.application.port.out.TransactionManager;
import com.discordia.bis.application.query.deletion.findDeletionWork.FindDeletionWork;
import com.discordia.bis.application.query.deletion.findDeletionWork.FindDeletionWorkHandler;
import com.discordia.bis.application.result.DeletionWorkResult;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public class TransactionallyFindDeletionWorkUseCaseImpl
    implements TransactionallyFindDeletionWorkUseCase {
  private final FindDeletionWorkHandler findDeletionWorkHandler;
  private final TransactionManager transactionManager;

  @Override
  public DeletionWorkResult handle(FindDeletionWork findDeletionWork) {
    return this.transactionManager.transact(
        () -> this.findDeletionWorkHandler.handle(findDeletionWork));
  }
}
