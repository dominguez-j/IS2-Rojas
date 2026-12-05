package com.discordia.user.domain.exception;

public class EmptyProfileUpdateException extends RuntimeException {
  public EmptyProfileUpdateException() {
    super("At least one profile field must be provided");
  }
}
