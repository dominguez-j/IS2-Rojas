package com.discordia.server.domain.exception.member;

public class MuteNotFoundException extends RuntimeException {
  public MuteNotFoundException(String message) {
    super(message);
  }
}
