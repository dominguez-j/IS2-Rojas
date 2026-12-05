package com.discordia.bis.application.exception;

public final class InvalidOperationResult extends IllegalArgumentException {
  public InvalidOperationResult() {
    super("A complete operation result is required");
  }
}
