package com.discordia.user.configuration.transactionalWrappers;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.discordia.user.application.command.expireavatarupload.ExpireAvatarUploadCommandHandler;
import com.discordia.user.application.command.processavatarvalidation.ProcessAvatarValidationCommandHandler;
import com.discordia.user.application.command.registeravatarupload.RegisterAvatarUploadCommandHandler;
import com.discordia.user.configuration.transactionalWrappers.avatar.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.SimpleTransactionStatus;

class TransactionalCommandHandlerTest {
  private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
  private final SimpleTransactionStatus transaction = new SimpleTransactionStatus();
  private final RegisterAvatarUploadCommandHandler register =
      mock(RegisterAvatarUploadCommandHandler.class);
  private final ProcessAvatarValidationCommandHandler validate =
      mock(ProcessAvatarValidationCommandHandler.class);
  private final ExpireAvatarUploadCommandHandler expire =
      mock(ExpireAvatarUploadCommandHandler.class);

  private ApplicationContextRunner runner() {
    when(transactions.getTransaction(any())).thenReturn(transaction);
    return new ApplicationContextRunner()
        .withUserConfiguration(TransactionsConfiguration.class)
        .withBean(PlatformTransactionManager.class, () -> transactions)
        .withBean(
            TransactionalRegisterAvatarUploadCommandHandler.class,
            () -> new TransactionalRegisterAvatarUploadCommandHandler(register))
        .withBean(
            TransactionalProcessAvatarValidationCommandHandler.class,
            () -> new TransactionalProcessAvatarValidationCommandHandler(validate))
        .withBean(
            TransactionalExpireAvatarUploadCommandHandler.class,
            () -> new TransactionalExpireAvatarUploadCommandHandler(expire));
  }

  @Test
  void appliesInheritedTransactionThroughEachSpecificHandlerInterface() {
    runner()
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              context.getBean(RegisterAvatarUploadCommandHandler.class).handle(null);
              context.getBean(ProcessAvatarValidationCommandHandler.class).handle(null);
              context.getBean(ExpireAvatarUploadCommandHandler.class).handle(null);
              verify(register).handle(null);
              verify(validate).handle(null);
              verify(expire).handle(null);
              verify(transactions, times(3)).getTransaction(any());
              verify(transactions, times(3)).commit(transaction);
              verify(transactions, never()).rollback(any());
            });
  }

  @Test
  void inheritedBoundaryRollsBackAndPropagatesDelegateFailure() {
    var failure = new IllegalStateException("Cannot persist result");
    doThrow(failure).when(validate).handle(null);
    runner()
        .run(
            context -> {
              var handler = context.getBean(ProcessAvatarValidationCommandHandler.class);
              assertThatThrownBy(() -> handler.handle(null)).isSameAs(failure);
              verify(transactions).rollback(transaction);
              verify(transactions, never()).commit(any());
            });
  }

  @Configuration(proxyBeanMethods = false)
  @EnableTransactionManagement
  static class TransactionsConfiguration {}
}
