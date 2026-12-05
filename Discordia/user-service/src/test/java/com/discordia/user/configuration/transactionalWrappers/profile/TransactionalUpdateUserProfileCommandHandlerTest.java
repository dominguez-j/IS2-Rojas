package com.discordia.user.configuration.transactionalWrappers.profile;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.command.updateprofile.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.SimpleTransactionStatus;

class TransactionalUpdateUserProfileCommandHandlerTest {
  private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
  private final UpdateUserProfileCommandHandler delegate =
      mock(UpdateUserProfileCommandHandler.class);
  private final SimpleTransactionStatus transaction = new SimpleTransactionStatus();

  private ApplicationContextRunner runner() {
    when(transactions.getTransaction(any())).thenReturn(transaction);
    return new ApplicationContextRunner()
        .withUserConfiguration(Transactions.class)
        .withBean(PlatformTransactionManager.class, () -> transactions)
        .withBean(
            TransactionalUpdateUserProfileCommandHandler.class,
            () -> new TransactionalUpdateUserProfileCommandHandler(delegate));
  }

  @Test
  void commitsThroughTheHandlerInterface() {
    runner()
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              context.getBean(UpdateUserProfileCommandHandler.class).handle(null);
              verify(delegate).handle(null);
              verify(transactions).commit(transaction);
              verify(transactions, never()).rollback(any());
            });
  }

  @Test
  void rollsBackWhenMutationOrPersistenceFails() {
    var failure = new IllegalStateException("Cannot save profile");
    when(delegate.handle(null)).thenThrow(failure);
    runner()
        .run(
            context -> {
              assertThatThrownBy(
                      () -> context.getBean(UpdateUserProfileCommandHandler.class).handle(null))
                  .isSameAs(failure);
              verify(transactions).rollback(transaction);
              verify(transactions, never()).commit(any());
            });
  }

  @Configuration(proxyBeanMethods = false)
  @EnableTransactionManagement
  static class Transactions {}
}
