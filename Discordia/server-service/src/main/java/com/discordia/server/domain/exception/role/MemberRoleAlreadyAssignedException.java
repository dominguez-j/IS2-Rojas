package com.discordia.server.domain.exception.role;

public class MemberRoleAlreadyAssignedException extends RuntimeException {
  public MemberRoleAlreadyAssignedException(String message) {
    super(message);
  }
}
