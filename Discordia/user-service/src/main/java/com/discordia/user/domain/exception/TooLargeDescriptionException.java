package com.discordia.user.domain.exception;

public class TooLargeDescriptionException extends RuntimeException {
  public TooLargeDescriptionException() {
    super("Description must be no longer than 2000 characters");
  }
}
