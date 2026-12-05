package com.discordia.user.domain.exception;

public class EmptyCreationDateException extends RuntimeException {
  public EmptyCreationDateException() {
    super("Creation date cannot be empty");
  }
}
