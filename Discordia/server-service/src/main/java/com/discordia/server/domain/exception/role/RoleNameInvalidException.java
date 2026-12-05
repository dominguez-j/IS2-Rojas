package com.discordia.server.domain.exception.role;

public class RoleNameInvalidException extends RuntimeException {
  public RoleNameInvalidException(String message) {
    super(message);
  }
}
