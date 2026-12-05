package com.discordia.server.domain.exception.member;

public class MemberBannedFromServerException extends RuntimeException {
  public MemberBannedFromServerException(String message) {
    super(message);
  }
}
