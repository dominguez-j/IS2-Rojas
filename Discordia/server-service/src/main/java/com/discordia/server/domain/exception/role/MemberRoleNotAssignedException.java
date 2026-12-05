package com.discordia.server.domain.exception.role;

public class MemberRoleNotAssignedException extends RuntimeException {
  public MemberRoleNotAssignedException(String message) {
    super(message);
  }
}
