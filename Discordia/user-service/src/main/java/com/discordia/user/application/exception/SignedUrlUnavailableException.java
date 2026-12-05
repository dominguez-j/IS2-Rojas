package com.discordia.user.application.exception;

public final class SignedUrlUnavailableException extends RuntimeException {
  public SignedUrlUnavailableException(Throwable cause) {
    super("Avatar upload signing is temporarily unavailable", cause);
  }
}
