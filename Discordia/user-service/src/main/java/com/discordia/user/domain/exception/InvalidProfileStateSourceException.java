package com.discordia.user.domain.exception;

public class InvalidProfileStateSourceException extends RuntimeException {
  public InvalidProfileStateSourceException(String message) {
    super(message);
  }
}
