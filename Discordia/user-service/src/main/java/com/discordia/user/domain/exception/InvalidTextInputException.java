package com.discordia.user.domain.exception;

public class InvalidTextInputException extends RuntimeException {
  public InvalidTextInputException(String field) {
    super(field + " contains unsupported control characters");
  }
}
