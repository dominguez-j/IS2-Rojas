package com.discordia.bis.adapter.shared;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.exception.PersistenceFailure;
import com.discordia.bis.application.port.out.TransactionManager;
import java.sql.SQLException;
import java.util.Objects;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.tasks.enabled", havingValue = "true")
public class TransactionUtilities implements TransactionManager {
  private final TransactionTemplate transactionTemplate;

  public <T> T transact(Supplier<T> work) {
    try {
      return Objects.requireNonNull(this.transactionTemplate.execute(status -> work.get()));
    } catch (DataAccessException | TransactionException failure) {
      throw translate(failure);
    }
  }

  public void mutate(Runnable work) {
    transact(
        () -> {
          work.run();
          return true;
        });
  }

  private RuntimeException translate(RuntimeException failure) {
    String sqlState = null;
    Throwable cause = failure;
    for (int depth = 0; cause != null && depth < 20; depth++, cause = cause.getCause()) {
      if (cause instanceof SQLException sql) {
        if (failure instanceof DataIntegrityViolationException
            && "23505".equals(sql.getSQLState())) {
          return new MessageConflict(failure);
        }
        if (sqlState == null) sqlState = sql.getSQLState();
      }
    }
    return new PersistenceFailure(failure, sqlState);
  }
}
