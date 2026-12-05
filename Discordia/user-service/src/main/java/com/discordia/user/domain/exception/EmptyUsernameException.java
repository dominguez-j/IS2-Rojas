package com.discordia.user.domain.exception;

public class EmptyUsernameException extends RuntimeException {
  public EmptyUsernameException() {
    super("Username cannot be empty");
  }
}
