package com.discordia.server.domain.exception.role;

public class PermissionInvalidException extends RuntimeException {
  public PermissionInvalidException(String message) {
    super(message);
  }
}
