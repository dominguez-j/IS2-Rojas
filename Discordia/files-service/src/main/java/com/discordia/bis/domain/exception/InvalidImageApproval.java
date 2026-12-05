package com.discordia.bis.domain.exception;

/** Descriptive failure with a constant, safe message. */
public final class InvalidImageApproval extends IllegalArgumentException {
  public InvalidImageApproval() {
    super("Approval requires accepted size and format");
  }

  public InvalidImageApproval(Throwable cause) {
    super("Approval requires accepted size and format", cause);
  }
}
