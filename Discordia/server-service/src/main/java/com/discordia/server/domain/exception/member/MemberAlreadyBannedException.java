package com.discordia.server.domain.exception.member;

public class MemberAlreadyBannedException extends RuntimeException {
  public MemberAlreadyBannedException(String message) {
    super(message);
  }
}
