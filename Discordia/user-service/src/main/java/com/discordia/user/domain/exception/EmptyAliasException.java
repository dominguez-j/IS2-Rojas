package com.discordia.user.domain.exception;

public class EmptyAliasException extends RuntimeException {
  public EmptyAliasException() {
    super("Alias cannot be empty");
  }
}
