package com.discordia.user.domain.exception;

public class InvalidUsernameException extends RuntimeException {
  public InvalidUsernameException(String username) {
    super("Invalid username (" + username + "). Username must be between 3 and 22 characters");
  }
}
