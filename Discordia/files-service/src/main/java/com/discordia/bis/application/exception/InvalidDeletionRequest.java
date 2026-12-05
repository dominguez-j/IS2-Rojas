package com.discordia.bis.application.exception;

public final class InvalidDeletionRequest extends IllegalArgumentException {
  public InvalidDeletionRequest() {
    super("Deletion request violates its contract");
  }
}
