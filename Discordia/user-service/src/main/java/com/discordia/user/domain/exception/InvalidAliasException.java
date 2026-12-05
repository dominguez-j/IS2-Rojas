package com.discordia.user.domain.exception;

public class InvalidAliasException extends RuntimeException {
  public InvalidAliasException(String alias) {
    super("Invalid alias (" + alias + "). Alias must be between 3 and 22 characters");
  }
}
