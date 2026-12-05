package com.discordia.server.domain.exception.role;

public class RoleAlreadyExistsException extends RuntimeException {
  public RoleAlreadyExistsException(String message) {
    super(message);
  }
}
