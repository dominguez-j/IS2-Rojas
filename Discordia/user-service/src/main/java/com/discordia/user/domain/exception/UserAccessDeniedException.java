package com.discordia.user.domain.exception;

public class UserAccessDeniedException extends RuntimeException {
  public UserAccessDeniedException(String message) {
    super(message);
  }
}
