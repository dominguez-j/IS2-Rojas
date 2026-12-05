package com.discordia.bis.application.exception;

import java.util.Optional;

/** Fallo técnico de persistencia; no convierte una entrada válida en un rechazo definitivo. */
public final class PersistenceFailure extends RuntimeException {
  private final String sqlState;

  public PersistenceFailure(Throwable cause) {
    this(cause, null);
  }

  public PersistenceFailure(Throwable cause, String sqlState) {
    super("Durable operation could not be confirmed", cause);
    this.sqlState = sqlState != null && sqlState.matches("[0-9A-Z]{5}") ? sqlState : null;
  }

  public Optional<String> sqlState() {
    return Optional.ofNullable(sqlState);
  }
}
