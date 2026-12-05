package com.discordia.user.domain.exception;

public class EmptyEmailException extends RuntimeException {
  public EmptyEmailException() {
    super("Email cannot be empty");
  }
}
