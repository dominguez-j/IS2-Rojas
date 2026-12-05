package com.discordia.bis.application.exception;

/** Descriptive failure with a constant, safe message. */
public final class TaskIdentityConflict extends IllegalStateException {
  public TaskIdentityConflict() {
    super("Task identity reused with different content");
  }

  public TaskIdentityConflict(Throwable cause) {
    super("Task identity reused with different content", cause);
  }
}
