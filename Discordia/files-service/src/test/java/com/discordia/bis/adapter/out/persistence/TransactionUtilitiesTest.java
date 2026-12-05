package com.discordia.bis.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.discordia.bis.adapter.shared.TransactionUtilities;
import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.exception.PersistenceFailure;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

class TransactionUtilitiesTest {
  @Test
  void duplicateIdentityIsTranslatedWithoutLeakingSqlIntoApplication() {
    var template = mock(TransactionTemplate.class);
    var cause =
        new DataIntegrityViolationException(
            "provider detail", new SQLException("duplicate", "23505"));
    when(template.execute(any())).thenThrow(cause);
    assertThatThrownBy(() -> new TransactionUtilities(template).transact(() -> true))
        .isInstanceOf(MessageConflict.class)
        .hasCause(cause);
  }

  @Test
  void otherConstraintsRemainTechnicalFailuresAndAreNotRejectedAsMessages() {
    var template = mock(TransactionTemplate.class);
    var cause =
        new DataIntegrityViolationException(
            "provider detail", new SQLException("constraint", "23514"));
    when(template.execute(any())).thenThrow(cause);
    assertThatThrownBy(() -> new TransactionUtilities(template).transact(() -> true))
        .isInstanceOf(PersistenceFailure.class)
        .isNotInstanceOf(MessageConflict.class)
        .satisfies(
            failure -> assertThat(((PersistenceFailure) failure).sqlState()).contains("23514"))
        .hasCause(cause);
  }

  @Test
  void failureAtCommitIsTranslatedEvenAfterWorkReturned() {
    var template = mock(TransactionTemplate.class);
    var cause = new TransactionSystemException("commit failed");
    var workFinished = new AtomicBoolean();
    when(template.execute(any()))
        .thenAnswer(
            invocation -> {
              TransactionCallback<?> callback = invocation.getArgument(0);
              callback.doInTransaction(new SimpleTransactionStatus());
              throw cause;
            });
    assertThatThrownBy(
            () -> new TransactionUtilities(template).mutate(() -> workFinished.set(true)))
        .isInstanceOf(PersistenceFailure.class)
        .hasCause(cause);
    assertThat(workFinished).isTrue();
  }
}
