package com.discordia.user.domain.exception;

public class InvalidEmailException extends RuntimeException {
  public InvalidEmailException() {
    super("Invalid email. Email must have a valid format and at most 40 characters");
  }
}
