package com.discordia.user.configuration.transactionalWrappers;

import java.util.Objects;
import java.util.function.Consumer;
import org.springframework.transaction.annotation.Transactional;

/** Shared transaction boundary; concrete wrappers preserve each application's handler interface. */
public abstract class TransactionalCommandHandler<C> {
  private final Consumer<C> delegate;

  protected TransactionalCommandHandler(Consumer<C> delegate) {
    this.delegate = Objects.requireNonNull(delegate);
  }

  @Transactional
  public void handle(C command) {
    delegate.accept(command);
  }
}
